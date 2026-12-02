package pt.fc.harness.agent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

/**
 * Garante que o agente só acede a ficheiros dentro da pasta do projeto.
 *
 * <p>Cada caminho pedido pelo Gemini é:
 * <ol>
 *   <li>relativo (caminhos absolutos são recusados);</li>
 *   <li>normalizado e confirmado dentro da pasta do projeto (bloqueia {@code ../});</li>
 *   <li>verificado componente a componente: nenhuma pasta ou ficheiro no caminho pode ser um link
 *       simbólico (um link podia apontar para fora do projeto);</li>
 *   <li>recusado se estiver numa pasta protegida ({@code .git}, {@code .perseus}, {@code target})
 *       ou for um ficheiro de segredos ({@code .env}).</li>
 * </ol>
 */
public final class PathGuard {

    /**
     * Pastas que o agente não pode ler nem escrever: {@code .git} (alterar hooks ou config permitiria
     * executar comandos no próximo commit do utilizador), {@code .perseus} (logs do próprio agente)
     * e {@code target} (resultado do build, gerado pelo Maven).
     */
    static final Set<String> PROTECTED_DIRS = Set.of(".git", ".perseus", "target");

    private final Path root;

    /**
     * Cria a proteção para uma pasta de projeto.
     *
     * @param projectDir pasta do projeto (tem de existir)
     * @throws IOException se a pasta não existir
     */
    public PathGuard(Path projectDir) throws IOException {
        this.root = projectDir.toRealPath();
    }

    /**
     * Pasta do projeto (caminho real, sem links).
     *
     * @return a raiz
     */
    public Path root() {
        return root;
    }

    /**
     * Valida um caminho pedido pelo agente.
     *
     * @param requested caminho relativo à pasta do projeto ({@code "."} é a própria pasta)
     * @return o caminho absoluto dentro do projeto (pode ainda não existir)
     * @throws IllegalArgumentException se o caminho for inválido ou sair do projeto
     */
    public Path resolve(String requested) {
        if (requested == null || requested.isBlank()) {
            throw new IllegalArgumentException("O caminho não pode ser vazio.");
        }
        if (requested.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("O caminho contém caracteres inválidos.");
        }
        Path relative;
        try {
            relative = Path.of(requested.strip());
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException("Caminho inválido: " + requested);
        }
        if (relative.isAbsolute() || requested.strip().startsWith("~")) {
            throw new IllegalArgumentException("Usa um caminho relativo à pasta do projeto: " + requested);
        }
        Path resolved = root.resolve(relative).normalize();
        if (!resolved.startsWith(root)) {
            throw new IllegalArgumentException("Caminho fora da pasta do projeto: " + requested);
        }
        Path inside = root.relativize(resolved);
        Path current = root;
        for (Path part : inside) {
            String name = part.toString();
            if (PROTECTED_DIRS.contains(name)) {
                throw new IllegalArgumentException("A pasta " + name + " está protegida: " + requested);
            }
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) {
                throw new IllegalArgumentException("Links simbólicos não são permitidos: " + root.relativize(current));
            }
        }
        if (isSecret(resolved)) {
            throw new IllegalArgumentException("Ficheiros de segredos (.env) não podem ser lidos nem alterados.");
        }
        return resolved;
    }

    /**
     * Valida um caminho que tem de ser um ficheiro existente.
     *
     * @param requested caminho relativo
     * @return o ficheiro
     * @throws IllegalArgumentException se não for um ficheiro normal dentro do projeto
     */
    public Path resolveExistingFile(String requested) {
        Path file = resolve(requested);
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("O ficheiro não existe: " + requested);
        }
        return file;
    }

    /**
     * Caminho relativo à raiz, com {@code /} como separador, para mostrar ao utilizador e ao modelo.
     *
     * @param path caminho dentro do projeto
     * @return o caminho relativo ({@code "."} para a raiz)
     */
    public String relative(Path path) {
        String text = root.relativize(path).toString().replace('\\', '/');
        return text.isEmpty() ? "." : text;
    }

    /** {@code .env} e variantes ({@code .env.local}) podem conter a chave da API; {@code .env.example} não. */
    static boolean isSecret(Path path) {
        Path fileName = path.getFileName();
        if (fileName == null) {
            return false;
        }
        String name = fileName.toString().toLowerCase(Locale.ROOT);
        return ".env".equals(name) || name.startsWith(".env.") && !".env.example".equals(name);
    }
}

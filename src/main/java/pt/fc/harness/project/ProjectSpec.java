package pt.fc.harness.project;

import java.util.Locale;
import java.util.regex.Pattern;
import javax.lang.model.SourceVersion;

/**
 * Identidade de um projeto novo: nome, coordenadas Maven e pacote Java base.
 * Todos os campos são validados na construção, por isso um {@code ProjectSpec} é sempre válido.
 *
 * @param name nome do projeto e da pasta criada (ex.: {@code ProjetoTeste})
 * @param groupId groupId Maven (ex.: {@code pt.exemplo})
 * @param artifactId artifactId Maven (ex.: {@code projeto-teste})
 * @param packageName pacote Java base (ex.: {@code pt.exemplo.projetoteste})
 */
public record ProjectSpec(String name, String groupId, String artifactId, String packageName) {

    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9_-]{0,49}");
    private static final Pattern ARTIFACT_ID = Pattern.compile("[a-z][a-z0-9]*(-[a-z0-9]+)*");
    private static final Pattern PACKAGE_SEGMENT = Pattern.compile("[a-z_][a-z0-9_]*");

    /**
     * Valida os campos.
     *
     * @throws IllegalArgumentException se algum campo for inválido
     */
    public ProjectSpec {
        requireValidName(name);
        requireValidPackage(groupId, "groupId");
        if (artifactId == null || !ARTIFACT_ID.matcher(artifactId).matches()) {
            throw new IllegalArgumentException("artifactId inválido: '" + artifactId + "'.");
        }
        requireValidPackage(packageName, "Pacote");
    }

    /**
     * Cria a especificação a partir do nome e do groupId, derivando o artifactId e o pacote.
     * Exemplo: {@code ("ProjetoTeste", "pt.exemplo")} dá artifactId {@code projeto-teste}
     * e pacote {@code pt.exemplo.projetoteste}.
     *
     * @param name nome do projeto
     * @param groupId groupId Maven
     * @return a especificação validada
     * @throws IllegalArgumentException se o nome ou o groupId forem inválidos
     */
    public static ProjectSpec of(String name, String groupId) {
        requireValidName(name);
        return new ProjectSpec(name, groupId, toArtifactId(name), groupId + "." + toPackageSegment(name));
    }

    /**
     * Caminho relativo correspondente ao pacote (ex.: {@code pt/exemplo/projetoteste}).
     *
     * @return o caminho com '/' como separador
     */
    public String packagePath() {
        return packageName.replace('.', '/');
    }

    /** "ProjetoTeste" → "projeto-teste"; "meu_app" → "meu-app". */
    static String toArtifactId(String name) {
        String dashed = name.replaceAll("([a-z0-9])([A-Z])", "$1-$2")
                .replace('_', '-')
                .toLowerCase(Locale.ROOT)
                .replaceAll("-+", "-");
        return dashed.endsWith("-") ? dashed.substring(0, dashed.length() - 1) : dashed;
    }

    /** "ProjetoTeste" → "projetoteste"; "meu-app" → "meuapp". */
    static String toPackageSegment(String name) {
        return name.toLowerCase(Locale.ROOT).replace("-", "");
    }

    private static void requireValidName(String name) {
        if (name == null || !NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Nome inválido: '" + name + "'. Usa 1 a 50 caracteres:"
                    + " letras, dígitos, '-' ou '_', a começar por uma letra.");
        }
    }

    private static void requireValidPackage(String value, String label) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException(label + " não pode ser vazio.");
        }
        for (String segment : value.split("\\.", -1)) {
            if (!PACKAGE_SEGMENT.matcher(segment).matches() || SourceVersion.isKeyword(segment)) {
                throw new IllegalArgumentException(label + " inválido: '" + value + "'. Cada parte separada"
                        + " por '.' deve ter letras minúsculas, dígitos ou '_', não começar por dígito"
                        + " e não ser uma palavra reservada do Java.");
            }
        }
    }
}

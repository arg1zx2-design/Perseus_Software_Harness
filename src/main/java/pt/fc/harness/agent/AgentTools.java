package pt.fc.harness.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.Writer;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.exec.ProcessRunner;
import pt.fc.harness.quality.CheckReport;
import pt.fc.harness.quality.DockerException;
import pt.fc.harness.quality.QualityChecker;

/**
 * As ferramentas que o Gemini pode pedir. É a única ponte entre o modelo e a máquina: o modelo
 * só escolhe uma ferramenta desta lista e os argumentos; o Perseus valida tudo e executa código
 * Java fixo. Não existe nenhuma ferramenta que execute comandos arbitrários.
 *
 * <ul>
 *   <li>{@code list_files}, {@code read_file}: só leitura, dentro do projeto ({@link PathGuard}).</li>
 *   <li>{@code write_file}: mostra as diferenças e pede autorização explícita ao utilizador.</li>
 *   <li>{@code run_tests}, {@code run_checks}: Maven, sempre dentro do Docker.</li>
 *   <li>{@code git_status}, {@code git_diff}: comandos git fixos, só de leitura. Não há commits.</li>
 * </ul>
 */
public final class AgentTools {

    static final int MAX_RESULT_CHARS = 20_000;
    static final int MAX_READ_BYTES = 100_000;
    static final int MAX_WRITE_CHARS = 100_000;
    static final int MAX_LIST_ENTRIES = 300;
    static final int MAX_LIST_DEPTH = 8;
    static final int MAX_DIFF_LINES = 60;
    private static final Duration GIT_TIMEOUT = Duration.ofSeconds(30);

    /**
     * Resultado de uma ferramenta, enviado ao modelo.
     *
     * @param text texto do resultado
     * @param error {@code true} se a ferramenta falhou ou foi recusada
     */
    public record Result(String text, boolean error) {
    }

    private final PathGuard guard;
    private final ProcessRunner runner;
    private final Supplier<QualityChecker> checker;
    private final Approver approver;
    private final Consumer<String> progress;

    /**
     * Cria as ferramentas para um projeto.
     *
     * @param guard proteção de caminhos do projeto
     * @param runner executor dos comandos git
     * @param checker verificador de qualidade (criado só quando é preciso o Docker)
     * @param approver pede autorização ao utilizador para escrever ficheiros
     * @param progress recebe mensagens de progresso para mostrar ao utilizador
     */
    public AgentTools(PathGuard guard, ProcessRunner runner, Supplier<QualityChecker> checker, Approver approver,
            Consumer<String> progress) {
        this.guard = guard;
        this.runner = runner;
        this.checker = checker;
        this.approver = approver;
        this.progress = progress;
    }

    /**
     * Declarações das ferramentas no formato da Interactions API ({@code type: function}).
     *
     * @return a lista de declarações
     */
    public static JsonArray declarations() {
        JsonArray tools = new JsonArray();
        tools.add(function("list_files", "Lista ficheiros e pastas do projeto (recursivo, ignora .git, target e"
                + " .perseus). Caminhos relativos à raiz do projeto.",
                properties("path", "Pasta a listar, relativa ao projeto. Por omissão a raiz (\".\")."),
                List.of()));
        tools.add(function("read_file", "Lê um ficheiro de texto do projeto (máximo " + MAX_READ_BYTES + " bytes).",
                properties("path", "Caminho do ficheiro, relativo ao projeto."), List.of("path")));
        JsonObject write = properties("path", "Caminho do ficheiro, relativo ao projeto.");
        write.add("content", stringProperty("Conteúdo completo do ficheiro (substitui o atual)."));
        tools.add(function("write_file", "Cria ou substitui um ficheiro de texto do projeto. O utilizador vê as"
                + " diferenças e tem de autorizar; se recusar, a alteração não é feita.", write,
                List.of("path", "content")));
        tools.add(function("run_tests", "Compila o projeto e corre os testes JUnit (mvn clean test, dentro de"
                + " Docker). Devolve os testes falhados ou os erros de compilação.", new JsonObject(), List.of()));
        tools.add(function("run_checks", "Verificação completa (mvn clean verify, dentro de Docker): Checkstyle,"
                + " testes, cobertura JaCoCo e SpotBugs. Usar no fim, para confirmar que tudo passa.",
                new JsonObject(), List.of()));
        tools.add(function("git_status", "Mostra o estado do repositório git do projeto (git status --short"
                + " --branch).", new JsonObject(), List.of()));
        tools.add(function("git_diff", "Mostra as alterações ainda não commitadas (git diff). Não inclui ficheiros"
                + " novos ainda não adicionados ao git.",
                properties("path", "Opcional: limitar a um ficheiro ou pasta, relativo ao projeto."), List.of()));
        return tools;
    }

    /**
     * Executa uma ferramenta pedida pelo modelo. Nunca lança exceções: argumentos inválidos,
     * recusas e falhas são devolvidos ao modelo como resultado de erro, para ele poder corrigir.
     *
     * @param name nome da ferramenta
     * @param arguments argumentos enviados pelo modelo
     * @return o resultado
     */
    public Result execute(String name, JsonObject arguments) {
        try {
            Result result = switch (name == null ? "" : name) {
                case "list_files" -> listFiles(arguments);
                case "read_file" -> readFile(arguments);
                case "write_file" -> writeFile(arguments);
                case "run_tests" -> runTests(arguments);
                case "run_checks" -> runChecks(arguments);
                case "git_status" -> gitStatus(arguments);
                case "git_diff" -> gitDiff(arguments);
                default -> new Result("Ferramenta desconhecida: " + name + ". Usa apenas as ferramentas declaradas.",
                        true);
            };
            return truncate(result);
        } catch (IllegalArgumentException e) {
            return new Result("Argumento inválido: " + e.getMessage(), true);
        } catch (DockerException | IllegalStateException e) {
            return new Result("O Docker não está disponível: " + e.getMessage(), true);
        } catch (IOException e) {
            return new Result("Erro de entrada/saída: " + e.getMessage(), true);
        }
    }

    private Result listFiles(JsonObject arguments) throws IOException {
        allowOnly(arguments, Set.of("path"));
        String requested = optionalString(arguments, "path");
        Path dir = guard.resolve(requested == null ? "." : requested);
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("Não é uma pasta: " + requested);
        }
        List<String> entries = new ArrayList<>();
        boolean[] truncated = {false};
        Files.walkFileTree(dir, EnumSet.noneOf(java.nio.file.FileVisitOption.class), MAX_LIST_DEPTH,
                new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path d, BasicFileAttributes attrs) {
                        if (d.equals(dir)) {
                            return FileVisitResult.CONTINUE;
                        }
                        Path fileName = d.getFileName();
                        if (fileName != null && PathGuard.PROTECTED_DIRS.contains(fileName.toString())) {
                            return FileVisitResult.SKIP_SUBTREE;
                        }
                        return add(guard.relative(d) + "/");
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                        String suffix = attrs.isSymbolicLink() ? " (link simbólico, inacessível)" : "";
                        return add(guard.relative(file) + suffix);
                    }

                    private FileVisitResult add(String entry) {
                        if (entries.size() >= MAX_LIST_ENTRIES) {
                            truncated[0] = true;
                            return FileVisitResult.TERMINATE;
                        }
                        entries.add(entry);
                        return FileVisitResult.CONTINUE;
                    }
                });
        entries.sort(null);
        String text = entries.isEmpty() ? "(pasta vazia)" : String.join("\n", entries);
        if (truncated[0]) {
            text += "\n[... lista cortada em " + MAX_LIST_ENTRIES + " entradas]";
        }
        return new Result(text, false);
    }

    private Result readFile(JsonObject arguments) throws IOException {
        allowOnly(arguments, Set.of("path"));
        Path file = guard.resolveExistingFile(requiredString(arguments, "path"));
        long size = Files.size(file);
        if (size > MAX_READ_BYTES) {
            throw new IllegalArgumentException("Ficheiro demasiado grande (" + size + " bytes; máximo "
                    + MAX_READ_BYTES + ").");
        }
        String text = decodeUtf8(Files.readAllBytes(file));
        if (text == null) {
            throw new IllegalArgumentException("O ficheiro não é texto UTF-8: " + guard.relative(file));
        }
        return new Result(text, false);
    }

    private Result writeFile(JsonObject arguments) throws IOException {
        allowOnly(arguments, Set.of("path", "content"));
        String requested = requiredString(arguments, "path");
        String content = requiredString(arguments, "content");
        if (content.length() > MAX_WRITE_CHARS) {
            throw new IllegalArgumentException("Conteúdo demasiado grande (máximo " + MAX_WRITE_CHARS
                    + " caracteres).");
        }
        Path file = guard.resolve(requested);
        if (file.equals(guard.root())) {
            throw new IllegalArgumentException("Indica o caminho de um ficheiro, não a pasta do projeto.");
        }
        boolean exists = Files.exists(file, LinkOption.NOFOLLOW_LINKS);
        List<String> before = List.of();
        if (exists) {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                throw new IllegalArgumentException("Já existe e não é um ficheiro: " + requested);
            }
            String current = decodeUtf8(Files.readAllBytes(file));
            if (current == null) {
                throw new IllegalArgumentException("O ficheiro atual não é texto UTF-8; não pode ser substituído.");
            }
            before = current.lines().toList();
        }
        String relative = guard.relative(file);
        String question = "O Gemini quer " + (exists ? "alterar" : "criar") + " o ficheiro " + relative + ":\n"
                + String.join("\n", LineDiff.diff(before, content.lines().toList(), MAX_DIFF_LINES));
        if (!approver.approve(question)) {
            return new Result("O utilizador recusou a alteração de " + relative + ". O ficheiro não foi alterado.",
                    true);
        }
        Path parent = file.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        guard.resolve(requested); // revalida: nada no caminho passou a ser um link entretanto
        try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS)) {
            writer.write(content);
        }
        return new Result("Ficheiro " + relative + " " + (exists ? "alterado" : "criado") + " ("
                + content.lines().count() + " linhas).", false);
    }

    private Result runTests(JsonObject arguments) throws DockerException, IOException {
        allowOnly(arguments, Set.of());
        CheckReport report = checker.get().runTests(guard.root(), progress);
        return new Result(report.format(), false);
    }

    private Result runChecks(JsonObject arguments) throws DockerException, IOException {
        allowOnly(arguments, Set.of());
        CheckReport report = checker.get().check(guard.root(), progress);
        return new Result(report.format(), false);
    }

    private Result gitStatus(JsonObject arguments) throws IOException {
        allowOnly(arguments, Set.of());
        return git(List.of("git", "status", "--short", "--branch"));
    }

    private Result gitDiff(JsonObject arguments) throws IOException {
        allowOnly(arguments, Set.of("path"));
        String requested = optionalString(arguments, "path");
        // Sem diff externo nem conversões de texto: o git não executa nenhum programa configurado.
        List<String> command = new ArrayList<>(List.of("git", "diff", "--no-ext-diff", "--no-textconv",
                "--no-color"));
        if (requested != null) {
            command.add("--");
            command.add(guard.relative(guard.resolve(requested)));
        }
        Result result = git(command);
        if (!result.error() && result.text().isBlank()) {
            return new Result("(sem alterações por commitar em ficheiros já seguidos pelo git)", false);
        }
        return result;
    }

    private Result git(List<String> command) throws IOException {
        ProcessResult result = runner.run(command, guard.root(), GIT_TIMEOUT);
        if (!result.succeeded()) {
            return new Result("O git falhou (o projeto é um repositório git?): " + result.output().strip(), true);
        }
        return new Result(result.output(), false);
    }

    private static Result truncate(Result result) {
        if (result.text().length() <= MAX_RESULT_CHARS) {
            return result;
        }
        return new Result(result.text().substring(0, MAX_RESULT_CHARS) + "\n[... resultado cortado: "
                + result.text().length() + " caracteres no total]", result.error());
    }

    /** Recusa argumentos que a ferramenta não declara. */
    private static void allowOnly(JsonObject arguments, Set<String> allowed) {
        for (String key : arguments.keySet()) {
            if (!allowed.contains(key)) {
                throw new IllegalArgumentException("argumento desconhecido '" + key + "'.");
            }
        }
    }

    private static String requiredString(JsonObject arguments, String key) {
        String value = optionalString(arguments, key);
        if (value == null) {
            throw new IllegalArgumentException("falta o argumento '" + key + "'.");
        }
        return value;
    }

    private static String optionalString(JsonObject arguments, String key) {
        JsonElement value = arguments.get(key);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
            throw new IllegalArgumentException("o argumento '" + key + "' tem de ser texto.");
        }
        return value.getAsString();
    }

    /** Descodifica UTF-8 estrito; devolve {@code null} para ficheiros binários. */
    private static String decodeUtf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    private static JsonObject function(String name, String description, JsonObject properties, List<String> required) {
        JsonObject parameters = new JsonObject();
        parameters.addProperty("type", "object");
        parameters.add("properties", properties);
        JsonArray requiredArray = new JsonArray();
        required.forEach(requiredArray::add);
        parameters.add("required", requiredArray);
        JsonObject tool = new JsonObject();
        tool.addProperty("type", "function");
        tool.addProperty("name", name);
        tool.addProperty("description", description);
        tool.add("parameters", parameters);
        return tool;
    }

    private static JsonObject properties(String name, String description) {
        JsonObject properties = new JsonObject();
        properties.add(name, stringProperty(description));
        return properties;
    }

    private static JsonObject stringProperty(String description) {
        JsonObject property = new JsonObject();
        property.addProperty("type", "string");
        property.addProperty("description", description);
        return property;
    }
}

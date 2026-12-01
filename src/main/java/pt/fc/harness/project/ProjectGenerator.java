package pt.fc.harness.project;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Cria um projeto novo copiando o template e substituindo a identidade do template
 * ({@code com.example:app}, pacote {@code com.example.app}) pela do projeto pedido.
 *
 * <p>O template é um projeto Maven válido por si só (a CI compila-o), por isso não usa marcadores
 * como {@code ${nome}}: o gerador substitui valores concretos e falha se o template mudar de forma
 * inesperada.
 */
public final class ProjectGenerator {

    static final String TEMPLATE_GROUP_ID = "com.example";
    static final String TEMPLATE_ARTIFACT_ID = "app";
    static final String TEMPLATE_PACKAGE = "com.example.app";

    private static final List<String> SOURCE_ROOTS = List.of("src/main/java", "src/test/java");
    private static final String BUILD_DIR = "target";

    private final Path templateDir;

    /**
     * Cria um gerador para um template.
     *
     * @param templateDir pasta do template
     */
    public ProjectGenerator(Path templateDir) {
        this.templateDir = templateDir.toAbsolutePath().normalize();
    }

    /**
     * Gera o projeto em {@code parentDir/<nome>}. Se algo falhar a meio, a pasta criada é apagada.
     *
     * @param spec identidade do projeto
     * @param parentDir pasta onde o projeto é criado (é criada se não existir)
     * @return a pasta do projeto criado
     * @throws FileAlreadyExistsException se a pasta do projeto já existir
     * @throws IOException se a cópia falhar
     */
    public Path generate(ProjectSpec spec, Path parentDir) throws IOException {
        Path target = parentDir.toAbsolutePath().normalize().resolve(spec.name());
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
            throw new FileAlreadyExistsException(target.toString(), null, "a pasta já existe");
        }
        Files.createDirectories(target);
        try {
            Files.walkFileTree(templateDir, new TemplateCopier(spec, target));
        } catch (IOException | RuntimeException e) {
            deleteRecursively(target);
            throw e;
        }
        return target;
    }

    /** Percorre o template e escreve cada ficheiro no destino, já adaptado ao projeto. */
    private final class TemplateCopier extends SimpleFileVisitor<Path> {

        private final ProjectSpec spec;
        private final Path target;

        TemplateCopier(ProjectSpec spec, Path target) {
            this.spec = spec;
            this.target = target;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            boolean isBuildOutput = !dir.equals(templateDir) && BUILD_DIR.equals(fileName(dir));
            return isBuildOutput ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
            if (!attrs.isRegularFile()) {
                // Links simbólicos poderiam apontar para fora do template: recusa-se em vez de copiar.
                throw new IOException("O template só pode conter ficheiros normais: " + file);
            }
            Path relative = templateDir.relativize(file);
            Path destination = target.resolve(mapPath(relative, spec));
            Files.createDirectories(Objects.requireNonNull(destination.getParent(), "destino sem pasta-mãe"));
            if (relative.equals(Path.of("pom.xml"))) {
                Files.writeString(destination, rewritePom(Files.readString(file, StandardCharsets.UTF_8), spec),
                        StandardCharsets.UTF_8);
            } else if (fileName(relative).endsWith(".java")) {
                Files.writeString(destination, rewriteJava(Files.readString(file, StandardCharsets.UTF_8), spec),
                        StandardCharsets.UTF_8);
            } else {
                // COPY_ATTRIBUTES preserva a permissão de execução do mvnw.
                Files.copy(file, destination, StandardCopyOption.COPY_ATTRIBUTES);
            }
            return FileVisitResult.CONTINUE;
        }
    }

    /** Move ficheiros de {@code src/.../java/com/example/app/...} para a pasta do pacote novo. */
    static Path mapPath(Path relative, ProjectSpec spec) {
        for (String root : SOURCE_ROOTS) {
            Path sourceRoot = Path.of(root);
            Path oldPackageDir = sourceRoot.resolve(TEMPLATE_PACKAGE.replace('.', '/'));
            if (relative.startsWith(oldPackageDir)) {
                return sourceRoot.resolve(spec.packagePath()).resolve(oldPackageDir.relativize(relative));
            }
        }
        return relative;
    }

    /** Substitui groupId, artifactId e name do próprio projeto no pom.xml. */
    static String rewritePom(String pom, ProjectSpec spec) {
        String result = replaceOnce(pom, "<groupId>" + TEMPLATE_GROUP_ID + "</groupId>",
                "<groupId>" + spec.groupId() + "</groupId>");
        result = replaceOnce(result, "<artifactId>" + TEMPLATE_ARTIFACT_ID + "</artifactId>",
                "<artifactId>" + spec.artifactId() + "</artifactId>");
        return replaceOnce(result, "<name>" + TEMPLATE_ARTIFACT_ID + "</name>", "<name>" + spec.name() + "</name>");
    }

    /** Substitui o pacote do template nas declarações {@code package} e {@code import}. */
    static String rewriteJava(String source, ProjectSpec spec) {
        return source.replace(TEMPLATE_PACKAGE, spec.packageName());
    }

    /** Substitui exatamente uma ocorrência; se houver zero ou várias, o template mudou e é melhor falhar. */
    static String replaceOnce(String text, String expected, String replacement) {
        int index = text.indexOf(expected);
        if (index < 0 || text.indexOf(expected, index + 1) >= 0) {
            throw new IllegalStateException("O pom.xml do template devia conter " + expected + " exatamente uma vez.");
        }
        return text.substring(0, index) + replacement + text.substring(index + expected.length());
    }

    /** Nome do último elemento do caminho; {@code getFileName()} devolve null para a raiz do sistema. */
    private static String fileName(Path path) {
        Path name = path.getFileName();
        return name == null ? "" : name.toString();
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}

package pt.fc.harness.quality;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import pt.fc.harness.exec.ProcessResult;

/**
 * Orquestra uma verificação completa: valida o projeto, prepara o Docker, corre o Maven e lê os relatórios.
 * É usado pelo comando {@code check} e, na etapa do agente, pela ferramenta {@code run_checks}.
 */
public final class QualityChecker {

    /**
     * {@code clean verify} com três propriedades que impedem o Maven de parar na primeira falha
     * (Checkstyle, testes, cobertura), para o relatório mostrar todos os problemas de uma vez.
     * O SpotBugs é o último passo do verify, por isso não precisa de propriedade.
     * O {@code clean} garante que nenhum relatório antigo é confundido com o atual.
     */
    static final List<String> VERIFY_ARGUMENTS = List.of(
            "-Dcheckstyle.failOnViolation=false",
            "-Dmaven.test.failure.ignore=true",
            "-Djacoco.haltOnFailure=false",
            "clean", "verify");

    /**
     * Só compila e corre os testes ({@code clean test}), sem o Checkstyle, para dar ao agente uma
     * resposta mais rápida do que o {@code verify} completo. Testes falhados não param o Maven:
     * o resultado é lido dos relatórios do Surefire.
     */
    static final List<String> TEST_ARGUMENTS = List.of(
            "-Dcheckstyle.skip=true",
            "-Dmaven.test.failure.ignore=true",
            "clean", "test");

    private static final int MAX_BUILD_OUTPUT_LINES = 20;

    private final DockerMavenRunner docker;
    private final ReportParser parser = new ReportParser();

    /**
     * Cria o verificador.
     *
     * @param docker executor do Maven em Docker
     */
    public QualityChecker(DockerMavenRunner docker) {
        this.docker = docker;
    }

    /**
     * Executa todas as verificações de qualidade do projeto dentro do Docker.
     *
     * @param projectDir pasta do projeto
     * @param progress recebe mensagens de progresso para mostrar ao utilizador
     * @return o relatório
     * @throws IllegalArgumentException se a pasta não for um projeto Maven
     * @throws DockerException se o Docker não estiver disponível ou a imagem não puder ser construída
     * @throws IOException se não for possível executar o docker
     */
    public CheckReport check(Path projectDir, Consumer<String> progress) throws DockerException, IOException {
        Path project = requireMavenProject(projectDir);
        progress.accept("Docker " + docker.serverVersion() + " disponível.");
        ensureImage(progress);
        progress.accept("A correr 'mvn clean verify' no contentor (a primeira vez descarrega as dependências)...");
        ProcessResult maven = docker.runMaven(project, VERIFY_ARGUMENTS);
        return parser.parse(project, maven);
    }

    /**
     * Compila o projeto e corre só os testes, dentro do Docker.
     *
     * @param projectDir pasta do projeto
     * @param progress recebe mensagens de progresso
     * @return relatório com a secção de testes
     * @throws IllegalArgumentException se a pasta não for um projeto Maven
     * @throws DockerException se o Docker não estiver disponível ou a imagem não puder ser construída
     * @throws IOException se não for possível executar o docker
     */
    public CheckReport runTests(Path projectDir, Consumer<String> progress) throws DockerException, IOException {
        Path project = requireMavenProject(projectDir);
        docker.serverVersion();
        ensureImage(progress);
        progress.accept("A correr 'mvn clean test' no contentor...");
        ProcessResult maven = docker.runMaven(project, TEST_ARGUMENTS);
        return parser.parseTests(project, maven);
    }

    /**
     * Constrói a imagem se ainda não existir.
     *
     * @param progress recebe mensagens de progresso
     * @throws DockerException se a construção falhar
     * @throws IOException se não for possível executar o docker
     */
    public void ensureImage(Consumer<String> progress) throws DockerException, IOException {
        if (docker.imageExists()) {
            return;
        }
        progress.accept("A construir a imagem " + docker.image() + " (só acontece na primeira vez)...");
        ProcessResult build = docker.buildImage();
        if (!build.succeeded()) {
            List<String> lines = build.output().lines().toList();
            String tail = String.join("\n", lines.subList(Math.max(0, lines.size() - MAX_BUILD_OUTPUT_LINES),
                    lines.size()));
            throw new DockerException("Não foi possível construir a imagem " + docker.image() + ":\n" + tail);
        }
    }

    /**
     * Confirma que a pasta existe e tem um {@code pom.xml}.
     *
     * @param projectDir pasta do projeto
     * @return o caminho absoluto normalizado
     * @throws IllegalArgumentException se a pasta não existir ou não for um projeto Maven
     */
    public static Path requireMavenProject(Path projectDir) {
        Path project = projectDir.toAbsolutePath().normalize();
        if (!Files.isDirectory(project)) {
            throw new IllegalArgumentException("A pasta não existe: " + project);
        }
        if (!Files.isRegularFile(project.resolve("pom.xml"))) {
            throw new IllegalArgumentException("Não é um projeto Maven (falta o pom.xml): " + project);
        }
        return project;
    }
}

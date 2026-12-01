package pt.fc.harness.quality;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.exec.ProcessRunner;

/**
 * Executa o Maven dentro de um contentor Docker. É o único caminho pelo qual o Perseus corre Maven.
 *
 * <p>O contentor:
 * <ul>
 *   <li>usa a imagem {@code perseus-runner}, construída a partir de {@code docker/Dockerfile};</li>
 *   <li>corre com o utilizador dono da pasta do projeto (nunca root) e sem capabilities;</li>
 *   <li>tem o sistema de ficheiros só de leitura, exceto o projeto, a cache Maven e {@code /tmp};</li>
 *   <li>tem limites de memória, CPU e número de processos, e é removido no fim.</li>
 * </ul>
 */
public final class DockerMavenRunner {

    static final String IMAGE_NAME = "perseus-runner";
    static final String CONTAINER_PROJECT = "/workspace";
    static final String CONTAINER_CACHE = "/m2";

    private static final Duration QUICK_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration BUILD_TIMEOUT = Duration.ofMinutes(15);
    private static final Duration MAVEN_TIMEOUT = Duration.ofMinutes(15);
    private static final int TAG_HEX_CHARS = 12;

    private final ProcessRunner runner;
    private final Path dockerDir;
    private final Path cacheDir;

    /**
     * Cria o executor.
     *
     * @param runner executor de processos (chama o comando {@code docker})
     * @param dockerDir pasta com o Dockerfile
     * @param cacheDir pasta do host usada como cache de dependências Maven entre execuções
     */
    public DockerMavenRunner(ProcessRunner runner, Path dockerDir, Path cacheDir) {
        this.runner = runner;
        this.dockerDir = dockerDir.toAbsolutePath().normalize();
        this.cacheDir = cacheDir.toAbsolutePath().normalize();
    }

    /**
     * Confirma que o Docker está instalado e o serviço responde.
     *
     * @return a versão do servidor Docker
     * @throws DockerException se o Docker não estiver instalado ou o serviço não responder
     */
    public String serverVersion() throws DockerException {
        ProcessResult result;
        try {
            result = runner.run(List.of("docker", "version", "--format", "{{.Server.Version}}"), dockerDir,
                    QUICK_TIMEOUT);
        } catch (IOException e) {
            throw new DockerException("O Docker não está instalado (comando 'docker' não encontrado).", e);
        }
        if (!result.succeeded()) {
            throw new DockerException("O Docker está instalado mas o serviço não responde (não está a correr"
                    + " ou este utilizador não tem permissão para o usar).\n" + result.output().strip());
        }
        return result.output().strip();
    }

    /**
     * Nome da imagem, com uma tag calculada a partir do conteúdo do Dockerfile. Se o Dockerfile
     * mudar, a tag muda e a imagem é reconstruída automaticamente; nunca se usa uma imagem desatualizada.
     *
     * @return por exemplo {@code perseus-runner:3f2a9c1b7d4e}
     * @throws IOException se o Dockerfile não puder ser lido
     */
    public String image() throws IOException {
        byte[] dockerfile = Files.readAllBytes(dockerDir.resolve("Dockerfile"));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(dockerfile);
            return IMAGE_NAME + ":" + HexFormat.of().formatHex(hash).substring(0, TAG_HEX_CHARS);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 é obrigatório em qualquer JVM", e);
        }
    }

    /**
     * Indica se a imagem já existe localmente.
     *
     * @return {@code true} se existir
     * @throws IOException se o Dockerfile não puder ser lido ou o docker não puder ser executado
     */
    public boolean imageExists() throws IOException {
        return runner.run(List.of("docker", "image", "inspect", "--format", "{{.Id}}", image()), dockerDir,
                QUICK_TIMEOUT).succeeded();
    }

    /**
     * Constrói a imagem a partir do Dockerfile.
     *
     * @return o resultado do {@code docker build}
     * @throws IOException se o Dockerfile não puder ser lido ou o docker não puder ser executado
     */
    public ProcessResult buildImage() throws IOException {
        return runner.run(List.of("docker", "build", "--tag", image(), dockerDir.toString()), dockerDir,
                BUILD_TIMEOUT);
    }

    /**
     * Corre {@code mvn} no contentor sobre a pasta do projeto.
     *
     * @param projectDir pasta do projeto (montada em {@code /workspace})
     * @param mavenArguments argumentos depois de {@code mvn -B -Dmaven.repo.local=/m2}
     * @return o resultado do Maven; {@code timedOut} se excedeu o tempo limite
     * @throws IOException se o docker não puder ser executado
     */
    public ProcessResult runMaven(Path projectDir, List<String> mavenArguments) throws IOException {
        Path project = projectDir.toRealPath();
        Files.createDirectories(cacheDir);
        String containerName = "perseus-" + UUID.randomUUID();
        List<String> command = runCommand(project, containerName, ownerOf(project), mavenArguments);
        ProcessResult result = runner.run(command, project, MAVEN_TIMEOUT);
        if (result.timedOut()) {
            // Matar o processo "docker run" não pára o contentor: é preciso removê-lo explicitamente.
            runner.run(List.of("docker", "rm", "--force", containerName), project, QUICK_TIMEOUT);
        }
        return result;
    }

    /** Monta o comando {@code docker run} completo. Separado para os testes verificarem cada opção. */
    List<String> runCommand(Path project, String containerName, Optional<String> user, List<String> mavenArguments)
            throws IOException {
        List<String> command = new ArrayList<>(List.of("docker", "run", "--rm", "--name", containerName));
        user.ifPresent(u -> command.addAll(List.of("--user", u)));
        command.addAll(List.of(
                "--cap-drop", "ALL",
                "--security-opt", "no-new-privileges",
                "--memory", "2g",
                "--cpus", "2",
                "--pids-limit", "512",
                "--read-only",
                "--tmpfs", "/tmp:rw,exec,size=512m",
                "--mount", bindMount(project, CONTAINER_PROJECT),
                "--mount", bindMount(cacheDir, CONTAINER_CACHE),
                "--workdir", CONTAINER_PROJECT,
                image(),
                "mvn", "-B", "-Dmaven.repo.local=" + CONTAINER_CACHE));
        command.addAll(mavenArguments);
        return command;
    }

    /**
     * Utilizador e grupo donos da pasta (formato {@code uid:gid}), para os ficheiros criados no
     * contentor pertencerem ao utilizador do host. Vazio em sistemas sem permissões Unix (Windows),
     * onde vale o utilizador sem privilégios definido na imagem.
     */
    static Optional<String> ownerOf(Path project) throws IOException {
        try {
            int uid = (Integer) Files.getAttribute(project, "unix:uid");
            int gid = (Integer) Files.getAttribute(project, "unix:gid");
            if (uid == 0) {
                throw new IllegalArgumentException("A pasta " + project + " pertence ao root;"
                        + " o Perseus não executa contentores como root.");
            }
            return Optional.of(uid + ":" + gid);
        } catch (UnsupportedOperationException e) {
            return Optional.empty();
        }
    }

    /** A sintaxe de --mount separa opções por vírgulas, por isso caminhos com vírgulas são recusados. */
    static String bindMount(Path source, String target) {
        String path = source.toString();
        if (path.contains(",")) {
            throw new IllegalArgumentException("O caminho não pode conter vírgulas: " + path);
        }
        return "type=bind,source=" + path + ",target=" + target;
    }
}

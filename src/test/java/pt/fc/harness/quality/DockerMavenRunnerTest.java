package pt.fc.harness.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static pt.fc.harness.exec.ScriptedProcessRunner.failed;
import static pt.fc.harness.exec.ScriptedProcessRunner.ok;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.exec.ScriptedProcessRunner;

class DockerMavenRunnerTest {

    @TempDir
    Path temp;

    private Path dockerDir;
    private Path project;
    private Path cache;

    @BeforeEach
    void setUp() throws IOException {
        dockerDir = Files.createDirectories(temp.resolve("docker"));
        Files.writeString(dockerDir.resolve("Dockerfile"), "FROM exemplo\n");
        project = Files.createDirectories(temp.resolve("projeto"));
        cache = temp.resolve("cache/m2");
    }

    private DockerMavenRunner docker(ScriptedProcessRunner runner) {
        return new DockerMavenRunner(runner, dockerDir, cache);
    }

    @Test
    void serverVersionWhenDockerIsRunning() throws DockerException {
        assertEquals("29.1.3", docker(new ScriptedProcessRunner((c, d) -> ok("29.1.3\n"))).serverVersion());
    }

    @Test
    void missingDockerGivesClearMessage() {
        ScriptedProcessRunner noDocker = new ScriptedProcessRunner((c, d) -> {
            throw new IOException("Cannot run program \"docker\"");
        });
        DockerException e = assertThrows(DockerException.class, () -> docker(noDocker).serverVersion());
        assertTrue(e.getMessage().contains("não está instalado"));
    }

    @Test
    void stoppedDaemonGivesClearMessage() {
        ScriptedProcessRunner stopped = new ScriptedProcessRunner((c, d) -> failed("Cannot connect to the daemon"));
        DockerException e = assertThrows(DockerException.class, () -> docker(stopped).serverVersion());
        assertTrue(e.getMessage().contains("serviço não responde"));
        assertTrue(e.getMessage().contains("Cannot connect"));
    }

    @Test
    void imageTagDependsOnDockerfileContent() throws IOException {
        DockerMavenRunner docker = docker(new ScriptedProcessRunner((c, d) -> ok("")));
        String first = docker.image();
        assertTrue(first.matches("perseus-runner:[0-9a-f]{12}"), first);
        assertEquals(first, docker.image());

        Files.writeString(dockerDir.resolve("Dockerfile"), "FROM outra\n");
        assertNotEquals(first, docker.image());
    }

    @Test
    void imageExistsAndBuildUseTheTag() throws IOException {
        ScriptedProcessRunner runner = new ScriptedProcessRunner((c, d) -> c.contains("inspect") ? failed("") : ok(""));
        DockerMavenRunner docker = docker(runner);

        assertFalse(docker.imageExists());
        assertTrue(docker.buildImage().succeeded());
        assertEquals(List.of("docker", "build", "--tag", docker.image(), dockerDir.toString()),
                runner.find("docker", "build"));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void runMavenUsesIsolatedContainer() throws IOException {
        ScriptedProcessRunner runner = new ScriptedProcessRunner((c, d) -> ok("[INFO] BUILD SUCCESS"));
        DockerMavenRunner docker = docker(runner);

        assertTrue(docker.runMaven(project, List.of("clean", "verify")).succeeded());

        List<String> run = runner.find("docker", "run");
        int uid = (Integer) Files.getAttribute(project, "unix:uid");
        int gid = (Integer) Files.getAttribute(project, "unix:gid");
        assertTrue(Collections.indexOfSubList(run, List.of("--user", uid + ":" + gid)) > 0);
        assertTrue(Collections.indexOfSubList(run, List.of("--cap-drop", "ALL")) > 0);
        assertTrue(Collections.indexOfSubList(run, List.of("--security-opt", "no-new-privileges")) > 0);
        assertTrue(run.contains("--read-only"));
        assertTrue(run.contains("--rm"));
        assertTrue(Collections.indexOfSubList(run, List.of("--memory", "2g")) > 0);
        assertTrue(Collections.indexOfSubList(run, List.of("--pids-limit", "512")) > 0);
        assertTrue(run.contains("type=bind,source=" + project.toRealPath() + ",target=/workspace"));
        assertTrue(run.contains("type=bind,source=" + cache + ",target=/m2"));
        assertEquals(List.of(docker.image(), "mvn", "-B", "-Dmaven.repo.local=/m2", "clean", "verify"),
                run.subList(run.size() - 6, run.size()));
        assertTrue(Files.isDirectory(cache), "a cache Maven é criada no host");
    }

    @Test
    void timeoutRemovesTheContainer() throws IOException {
        ScriptedProcessRunner runner = new ScriptedProcessRunner((c, d) ->
                c.get(1).equals("run") ? new ProcessResult(-1, "", true) : ok(""));
        ProcessResult result = docker(runner).runMaven(project, List.of("verify"));

        assertTrue(result.timedOut());
        List<String> run = runner.find("docker", "run");
        String name = run.get(run.indexOf("--name") + 1);
        assertEquals(List.of("docker", "rm", "--force", name), runner.find("docker", "rm"));
    }

    @Test
    void containerWithoutUserOnSystemsWithoutUnixOwners() throws IOException {
        DockerMavenRunner docker = docker(new ScriptedProcessRunner((c, d) -> ok("")));
        List<String> command = docker.runCommand(project, "perseus-x", Optional.empty(), List.of("verify"));
        assertFalse(command.contains("--user"));
    }

    @Test
    void pathsWithCommasAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> DockerMavenRunner.bindMount(Path.of("/tmp/a,b"), "/workspace"));
    }
}

package pt.fc.harness.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static pt.fc.harness.exec.ScriptedProcessRunner.failed;
import static pt.fc.harness.exec.ScriptedProcessRunner.ok;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pt.fc.harness.exec.ScriptedProcessRunner;

class QualityCheckerTest {

    @TempDir
    Path temp;

    private Path dockerDir;
    private Path project;
    private final List<String> progress = new ArrayList<>();

    @BeforeEach
    void setUp() throws IOException {
        dockerDir = Files.createDirectories(temp.resolve("docker"));
        Files.writeString(dockerDir.resolve("Dockerfile"), "FROM exemplo\n");
        project = Files.createDirectories(temp.resolve("projeto"));
        Reports.pom(project, Reports.POM);
    }

    /** Simula o Docker: imagem presente ou não, e um "mvn" que escreve relatórios que passam. */
    private ScriptedProcessRunner fakeDocker(boolean imagePresent, boolean buildWorks) {
        return new ScriptedProcessRunner((command, dir) -> {
            if (command.contains("version")) {
                return ok("29.1.3");
            }
            if (command.contains("inspect")) {
                return imagePresent ? ok("sha256:abc") : failed("No such image");
            }
            if (command.contains("build")) {
                return buildWorks ? ok("") : failed("passo 1\npasso 2\nERRO na construção");
            }
            if (command.contains("mvn")) {
                try {
                    Reports.allPassing(dir);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return ok("[INFO] BUILD SUCCESS");
            }
            return failed("comando inesperado " + command);
        });
    }

    private QualityChecker checker(ScriptedProcessRunner runner) {
        return new QualityChecker(new DockerMavenRunner(runner, dockerDir, temp.resolve("m2")));
    }

    @Test
    void fullCheckWithExistingImage() throws Exception {
        ScriptedProcessRunner runner = fakeDocker(true, true);
        CheckReport report = checker(runner).check(project, progress::add);

        assertTrue(report.passed());
        assertTrue(runner.commands().stream().noneMatch(c -> c.contains("build")));
        List<String> run = runner.find("docker", "run");
        assertEquals(QualityChecker.VERIFY_ARGUMENTS, run.subList(run.size() - 5, run.size()));
        assertTrue(progress.get(0).contains("29.1.3"));
    }

    @Test
    void buildsImageWhenMissing() throws Exception {
        ScriptedProcessRunner runner = fakeDocker(false, true);
        checker(runner).check(project, progress::add);

        runner.find("docker", "build");
        assertTrue(progress.stream().anyMatch(p -> p.contains("A construir a imagem")));
    }

    @Test
    void failedImageBuildShowsTheEndOfTheOutput() {
        DockerException e = assertThrows(DockerException.class,
                () -> checker(fakeDocker(false, false)).check(project, progress::add));
        assertTrue(e.getMessage().contains("ERRO na construção"));
    }

    @Test
    void dockerUnavailableStopsBeforeMaven() {
        ScriptedProcessRunner runner = new ScriptedProcessRunner((c, d) -> failed("daemon parado"));
        assertThrows(DockerException.class, () -> checker(runner).check(project, progress::add));
        assertFalse(runner.commands().stream().anyMatch(c -> c.contains("mvn")));
    }

    @Test
    void rejectsFoldersThatAreNotMavenProjects() throws IOException {
        Path empty = Files.createDirectories(temp.resolve("vazio"));
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> checker(fakeDocker(true, true)).check(empty, progress::add));
        assertTrue(e.getMessage().contains("pom.xml"));
        assertThrows(IllegalArgumentException.class,
                () -> QualityChecker.requireMavenProject(temp.resolve("nao-existe")));
    }

    @Test
    void runTestsOnlyCompilesAndTests() throws Exception {
        ScriptedProcessRunner runner = fakeDocker(true, true);
        CheckReport report = checker(runner).runTests(project, progress::add);

        List<String> run = runner.find("docker", "run");
        assertEquals(QualityChecker.TEST_ARGUMENTS, run.subList(run.size() - 4, run.size()));
        assertEquals(1, report.sections().size());
        assertEquals("Testes (JUnit)", report.sections().get(0).name());
        assertTrue(report.passed());
    }

    @Test
    void verifyArgumentsKeepEveryCheckRunning() {
        assertEquals(List.of("-Dcheckstyle.failOnViolation=false", "-Dmaven.test.failure.ignore=true",
                "-Djacoco.haltOnFailure=false", "clean", "verify"), QualityChecker.VERIFY_ARGUMENTS);
    }
}

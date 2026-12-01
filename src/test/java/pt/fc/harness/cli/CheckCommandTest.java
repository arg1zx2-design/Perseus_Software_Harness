package pt.fc.harness.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static pt.fc.harness.exec.ScriptedProcessRunner.failed;
import static pt.fc.harness.exec.ScriptedProcessRunner.ok;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pt.fc.harness.exec.ProcessRunner;
import pt.fc.harness.exec.ScriptedProcessRunner;
import pt.fc.harness.project.PerseusHome;

/** Testa o comando check pela CLI, com o Dockerfile real e um Docker simulado. */
class CheckCommandTest {

    @TempDir
    Path temp;

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    private int run(ProcessRunner runner, PerseusHome home, String... args) {
        Main.Io io = new Main.Io(new BufferedReader(new StringReader("")), new PrintWriter(out),
                new PrintWriter(err), false, false);
        return Main.run(args, io, new Context(home, runner, Map.of(), temp.resolve("m2")));
    }

    private Path project() throws IOException {
        Path project = Files.createDirectories(temp.resolve("projeto"));
        Files.writeString(project.resolve("pom.xml"), "<project/>");
        return project;
    }

    /** Docker simulado em que o "mvn" escreve um relatório de testes com o número de falhas dado. */
    private static ScriptedProcessRunner docker(int failedTests) {
        return new ScriptedProcessRunner((command, dir) -> {
            if (command.contains("mvn")) {
                try {
                    Path reports = Files.createDirectories(dir.resolve("target/surefire-reports"));
                    Files.writeString(reports.resolve("TEST-x.xml"), "<testsuite tests=\"3\" failures=\""
                            + failedTests + "\" errors=\"0\" skipped=\"0\"/>");
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return failedTests == 0 ? ok("[INFO] BUILD SUCCESS") : failed("[ERROR] There are test failures.");
            }
            return ok("29.1.3");
        });
    }

    private static PerseusHome realHome() {
        return PerseusHome.detect(null, Path.of(""));
    }

    @Test
    void passingProjectReturnsZero() throws IOException {
        assertEquals(CheckCommand.EXIT_PASSED, run(docker(0), realHome(), "check", project().toString()));
        assertTrue(out.toString().contains("» Docker 29.1.3 disponível."));
        assertTrue(out.toString().contains("[OK        ] Testes (JUnit)"));
        assertTrue(out.toString().contains("Resultado: PASSOU"));
    }

    @Test
    void failingProjectReturnsOne() throws IOException {
        assertEquals(CheckCommand.EXIT_FAILED, run(docker(1), realHome(), "check", project().toString()));
        assertTrue(out.toString().contains("[FALHOU    ] Testes (JUnit)"));
        // A secção de testes já explica a falha: os erros do Maven não são repetidos.
        assertTrue(!out.toString().contains("There are test failures."));
    }

    @Test
    void folderWithoutPomIsUsageError() {
        assertEquals(CheckCommand.EXIT_USAGE, run(docker(0), realHome(), "check", temp.toString()));
        assertTrue(err.toString().contains("falta o pom.xml"));
    }

    @Test
    void missingProjectArgumentIsUsageError() {
        assertEquals(CheckCommand.EXIT_USAGE, run(docker(0), realHome(), "check"));
    }

    @Test
    void dockerUnavailableReturnsThreeAndSuggestsDoctor() throws IOException {
        ScriptedProcessRunner noDocker = new ScriptedProcessRunner((c, d) -> {
            throw new IOException("Cannot run program \"docker\"");
        });
        assertEquals(CheckCommand.EXIT_DOCKER, run(noDocker, realHome(), "check", project().toString()));
        assertTrue(err.toString().contains("não está instalado"));
        assertTrue(err.toString().contains("perseus doctor"));
    }

    @Test
    void missingDockerfileReturnsThree() throws IOException {
        PerseusHome wrongHome = PerseusHome.detect(temp.toString(), Path.of(""));
        assertEquals(CheckCommand.EXIT_DOCKER, run(docker(0), wrongHome, "check", project().toString()));
        assertTrue(err.toString().contains("Dockerfile não encontrado"));
    }

    @Test
    void ioErrorWhileRunningMavenReturnsThree() throws IOException {
        ScriptedProcessRunner broken = new ScriptedProcessRunner((c, d) -> {
            if (c.contains("mvn")) {
                throw new IOException("falhou a meio");
            }
            return ok("29.1.3");
        });
        assertEquals(CheckCommand.EXIT_DOCKER, run(broken, realHome(), "check", project().toString()));
        assertTrue(err.toString().contains("falhou a meio"));
    }
}

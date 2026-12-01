package pt.fc.harness.exec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

/** Usa o próprio {@code java} da JVM de testes, que existe sempre, e comandos POSIX simples. */
class SystemProcessRunnerTest {

    private static final String JAVA = Path.of(System.getProperty("java.home"), "bin", "java").toString();
    private static final Path HERE = Path.of("");
    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final SystemProcessRunner runner = new SystemProcessRunner();

    @Test
    void capturesOutputAndExitCode() throws IOException {
        ProcessResult result = runner.run(List.of(JAVA, "-version"), HERE, TIMEOUT);
        assertTrue(result.succeeded());
        assertTrue(result.output().contains("version"), result.output());
    }

    @Test
    void reportsFailureExitCode() throws IOException {
        ProcessResult result = runner.run(List.of(JAVA, "--opcao-que-nao-existe"), HERE, TIMEOUT);
        assertFalse(result.succeeded());
        assertFalse(result.timedOut());
        assertTrue(result.exitCode() != 0);
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void argumentsAreNotInterpretedByShell() throws IOException {
        ProcessResult result = runner.run(List.of("echo", "a; rm -rf x", "$(whoami)"), HERE, TIMEOUT);
        assertEquals("a; rm -rf x $(whoami)\n", result.output());
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void killsProcessAfterTimeout() throws IOException {
        long start = System.nanoTime();
        ProcessResult result = runner.run(List.of("sleep", "30"), HERE, Duration.ofMillis(300));
        assertTrue(result.timedOut());
        assertFalse(result.succeeded());
        assertEquals(-1, result.exitCode());
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 10);
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void truncatesVeryLongOutput() throws IOException {
        ProcessResult result = runner.run(List.of("head", "-c", "300000", "/dev/zero"), HERE, TIMEOUT);
        assertTrue(result.output().endsWith(SystemProcessRunner.TRUNCATED_NOTICE));
        assertEquals(SystemProcessRunner.MAX_OUTPUT_CHARS + SystemProcessRunner.TRUNCATED_NOTICE.length(),
                result.output().length());
    }

    @Test
    void missingProgramThrows() {
        assertThrows(IOException.class,
                () -> runner.run(List.of("programa-que-nao-existe-perseus"), HERE, TIMEOUT));
    }

    @Test
    void emptyCommandIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> runner.run(List.of(), HERE, TIMEOUT));
    }
}

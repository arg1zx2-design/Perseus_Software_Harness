package pt.fc.harness.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;

class MainTest {

    private static final int EXIT_OK = 0;
    private static final int EXIT_USAGE = 2;

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    private int run(String input, String... args) {
        return Main.run(args, new BufferedReader(new StringReader(input)), new PrintWriter(out), new PrintWriter(err));
    }

    private int runShell(String input) {
        return run(input);
    }

    @Test
    void helpOptionShowsProgramName() {
        assertEquals(EXIT_OK, run("", "--help"));
        assertTrue(out.toString().contains("perseus"));
    }

    @Test
    void helpSubcommandShowsProgramName() {
        assertEquals(EXIT_OK, run("", "help"));
        assertTrue(out.toString().contains("perseus"));
    }

    @Test
    void versionOptionShowsVersion() {
        assertEquals(EXIT_OK, run("", "--version"));
        assertTrue(out.toString().contains("0.1.0"));
    }

    @Test
    void unknownOptionIsUsageError() {
        assertEquals(EXIT_USAGE, run("", "--nao-existe"));
    }

    @Test
    void noArgumentsOpensShellAndLeavesOnEndOfInput() {
        assertEquals(EXIT_OK, runShell(""));
        assertTrue(out.toString().contains("perseus>"));
    }

    @Test
    void shellExecutesHelpAndExits() {
        assertEquals(EXIT_OK, runShell("help\nexit\n"));
        assertTrue(out.toString().contains("Usage: perseus"));
    }

    @Test
    void shellStopsOnQuitAndIgnoresEmptyLines() {
        assertEquals(EXIT_OK, runShell("\n   \nquit\nhelp\n"));
        assertFalse(out.toString().contains("Usage: perseus"));
    }

    @Test
    void shellReportsUnknownCommandAndKeepsRunning() {
        assertEquals(EXIT_OK, runShell("nao-existe\nhelp\nexit\n"));
        assertFalse(err.toString().isEmpty());
        assertTrue(out.toString().contains("Usage: perseus"));
    }
}

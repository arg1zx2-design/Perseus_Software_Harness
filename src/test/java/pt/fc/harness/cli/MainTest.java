package pt.fc.harness.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import pt.fc.harness.project.PerseusHome;

class MainTest {

    private static final int EXIT_OK = 0;
    private static final int EXIT_USAGE = 2;

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    private int run(String input, String... args) {
        return runWithColor(input, false, args);
    }

    private int runWithColor(String input, boolean color, String... args) {
        BufferedReader in = new BufferedReader(new StringReader(input));
        Main.Io io = new Main.Io(in, new PrintWriter(out), new PrintWriter(err), false, color);
        Context context = new Context(PerseusHome.detect(null, Path.of("")), new FakeProcessRunner(), Map.of(),
                Path.of("target/m2-nao-usado"));
        return Main.run(args, io, context);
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
    void versionOptionShowsVersionFromPom() {
        assertEquals(EXIT_OK, run("", "--version"));
        assertTrue(out.toString().contains("perseus 1.0.0"), out.toString());
    }

    @Test
    void helpListsAllCommands() {
        assertEquals(EXIT_OK, run("", "help"));
        assertTrue(out.toString().contains("new"));
        assertTrue(out.toString().contains("check"));
        assertTrue(out.toString().contains("doctor"));
        assertTrue(out.toString().contains("agent"));
    }

    @Test
    void unknownOptionIsUsageError() {
        assertEquals(EXIT_USAGE, run("", "--nao-existe"));
    }

    @Test
    void noArgumentsOpensShellAndLeavesOnEndOfInput() {
        assertEquals(EXIT_OK, runShell(""));
        assertTrue(out.toString().contains("perseus>"));
        assertFalse(out.toString().contains("\u001B"));
    }

    @Test
    void shellShowsProgramNameInYellowWhenColorIsOn() {
        assertEquals(EXIT_OK, runWithColor("", true));
        assertTrue(out.toString().contains("\u001B[33mperseus\u001B[0m>"));
    }

    @Test
    void colorOnlyOnRealTerminalWithoutNoColor() {
        assertTrue(Main.colorAllowed(true, null));
        assertTrue(Main.colorAllowed(true, ""));
        assertFalse(Main.colorAllowed(true, "1"));
        assertFalse(Main.colorAllowed(false, null));
    }

    @Test
    void shellExecutesHelpAndExits() {
        assertEquals(EXIT_OK, runShell("help\nexit\n"));
        assertTrue(out.toString().contains("Utilização: perseus"));
    }

    @Test
    void shellStopsOnQuitAndIgnoresEmptyLines() {
        assertEquals(EXIT_OK, runShell("\n   \nquit\nhelp\n"));
        assertFalse(out.toString().contains("Utilização: perseus"));
    }

    @Test
    void shellStopsOnQ() {
        assertEquals(EXIT_OK, runShell("q\nhelp\n"));
        assertFalse(out.toString().contains("Utilização: perseus"));
        assertTrue(out.toString().contains("'exit' ou 'q' para sair"));
    }

    @Test
    void shellStopsOnExitWithSurroundingSpaces() {
        assertEquals(EXIT_OK, runShell("  exit  \nhelp\n"));
        assertFalse(out.toString().contains("Utilização: perseus"));
    }

    @Test
    void helpIsInPortuguese() {
        assertEquals(EXIT_OK, run("", "help"));
        String help = out.toString();
        assertTrue(help.contains("Utilização: perseus [-hV] [COMANDO]"), help);
        assertTrue(help.contains("Comandos:"), help);
        assertTrue(help.contains("Mostra esta ajuda e termina."), help);
        assertTrue(help.contains("Mostra a lista de comandos ou a ajuda de um comando."), help);
        for (String english : new String[] {"Usage:", "Commands:", "Show this help", "Print version",
            "Display help", "COMMAND"}) {
            assertFalse(help.contains(english), english);
        }
    }

    @Test
    void helpOfEachCommandIsInPortuguese() {
        for (String command : new String[] {"help", "new", "check", "doctor", "agent"}) {
            assertEquals(EXIT_OK, run("", "help", command));
        }
        String help = out.toString();
        assertTrue(help.contains("Utilização: perseus check"), help);
        assertTrue(help.contains("Comando cuja ajuda deve ser mostrada."), help);
        assertFalse(help.contains("Usage:"), help);
        assertFalse(help.contains("Show this help"), help);
        assertFalse(help.contains("Print version"), help);
    }

    @Test
    void helpOfUnknownCommandIsUsageError() {
        assertEquals(EXIT_USAGE, run("", "help", "nao-existe"));
        assertTrue(err.toString().contains("Comando desconhecido: 'nao-existe'."), err.toString());
    }

    @Test
    void shellReportsUnknownCommandAndKeepsRunning() {
        assertEquals(EXIT_OK, runShell("nao-existe\nhelp\nexit\n"));
        assertFalse(err.toString().isEmpty());
        assertTrue(out.toString().contains("Utilização: perseus"));
    }
}

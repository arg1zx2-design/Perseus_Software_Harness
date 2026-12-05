package pt.fc.harness.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.junit.jupiter.api.Test;

/**
 * Testa a edição de linha com um terminal da JLine ligado a streams em memória: as teclas são os
 * bytes que um terminal real enviaria. O Ctrl+C não é testado aqui: num terminal real é o sistema
 * operativo que o transforma num sinal, o que um terminal em memória não faz.
 */
class TerminalLineSourceTest {

    private static final String UP = "\u001B[A";
    private static final String UP_APPLICATION_MODE = "\u001BOA";
    private static final String DOWN = "\u001B[B";
    private static final String LEFT = "\u001B[D";
    private static final String ENTER = "\r";

    private static String[] type(String keys, int lines) throws IOException {
        ByteArrayInputStream in = new ByteArrayInputStream(keys.getBytes(StandardCharsets.UTF_8));
        try (Terminal terminal = TerminalBuilder.builder()
                .system(false)
                .streams(in, new ByteArrayOutputStream())
                .type("xterm")
                .encoding(StandardCharsets.UTF_8)
                .build()) {
            TerminalLineSource source = new TerminalLineSource(terminal);
            String[] read = new String[lines];
            for (int i = 0; i < lines; i++) {
                read[i] = source.readLine("perseus> ");
            }
            return read;
        }
    }

    @Test
    void readsTypedLines() throws IOException {
        String[] lines = type("help new" + ENTER + "doctor" + ENTER, 2);
        assertEquals("help new", lines[0]);
        assertEquals("doctor", lines[1]);
    }

    @Test
    void upArrowRepeatsPreviousCommand() throws IOException {
        String[] lines = type("help new" + ENTER + "doctor" + ENTER + UP + UP + ENTER, 3);
        assertEquals("help new", lines[2]);
    }

    @Test
    void upArrowInApplicationModeAlsoWorks() throws IOException {
        String[] lines = type("doctor" + ENTER + UP_APPLICATION_MODE + ENTER, 2);
        assertEquals("doctor", lines[1]);
    }

    @Test
    void downArrowMovesForwardInHistory() throws IOException {
        String[] lines = type("primeiro" + ENTER + "segundo" + ENTER + UP + UP + DOWN + ENTER, 3);
        assertEquals("segundo", lines[2]);
    }

    @Test
    void leftArrowEditsInTheMiddleOfTheLine() throws IOException {
        String[] lines = type("hlp new" + LEFT.repeat(6) + "e" + ENTER, 1);
        assertEquals("help new", lines[0]);
    }

    @Test
    void exclamationMarksAreNotExpanded() throws IOException {
        String[] lines = type("doctor" + ENTER + "agent . \"corrige isto!!\"" + ENTER, 2);
        assertEquals("agent . \"corrige isto!!\"", lines[1]);
    }

    @Test
    void endOfInputReturnsNull() throws IOException {
        assertNull(type("", 1)[0]);
    }
}

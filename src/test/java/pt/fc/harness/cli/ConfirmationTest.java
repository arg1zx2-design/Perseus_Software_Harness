package pt.fc.harness.cli;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import org.junit.jupiter.api.Test;

class ConfirmationTest {

    private final StringWriter out = new StringWriter();

    private boolean answer(String input) throws IOException {
        return Confirmation.ask("Continuar?", new BufferedReader(new StringReader(input)), new PrintWriter(out));
    }

    @Test
    void acceptsSAndSim() throws IOException {
        assertTrue(answer("s\n"));
        assertTrue(answer(" SIM \n"));
    }

    @Test
    void anythingElseIsNo() throws IOException {
        assertFalse(answer("\n"));
        assertFalse(answer("n\n"));
        assertFalse(answer("yes\n"));
        assertFalse(answer(""));
    }

    @Test
    void showsQuestionWithDefault() throws IOException {
        answer("n\n");
        assertTrue(out.toString().contains("Continuar? [s/N]"));
    }
}

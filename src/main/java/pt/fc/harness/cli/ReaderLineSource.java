package pt.fc.harness.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;

/**
 * Lê linhas de um {@link BufferedReader}, sem edição nem histórico. Usado quando não há um terminal
 * real (scripts, CI, testes) ou quando não foi possível preparar o terminal.
 */
final class ReaderLineSource implements LineSource {

    private final BufferedReader in;
    private final PrintWriter out;

    ReaderLineSource(BufferedReader in, PrintWriter out) {
        this.in = in;
        this.out = out;
    }

    @Override
    public String readLine(String prompt) throws IOException {
        out.print(prompt);
        out.flush();
        return in.readLine();
    }
}

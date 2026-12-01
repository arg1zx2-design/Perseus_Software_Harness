package pt.fc.harness.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.Locale;

/**
 * Pergunta de sim/não ao utilizador. A resposta por omissão é "não": só "s" ou "sim" confirmam.
 */
final class Confirmation {

    private Confirmation() {
    }

    /**
     * Mostra a pergunta e lê uma linha.
     *
     * @param question pergunta a mostrar
     * @param in origem da resposta
     * @param out destino da pergunta
     * @return {@code true} apenas se o utilizador respondeu "s" ou "sim"
     * @throws IOException se não for possível ler a resposta
     */
    static boolean ask(String question, BufferedReader in, PrintWriter out) throws IOException {
        out.print(question + " [s/N] ");
        out.flush();
        String line = in.readLine();
        if (line == null) {
            return false;
        }
        String answer = line.strip().toLowerCase(Locale.ROOT);
        return "s".equals(answer) || "sim".equals(answer);
    }
}

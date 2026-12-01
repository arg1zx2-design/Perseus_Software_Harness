package pt.fc.harness.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import picocli.CommandLine;

/**
 * Terminal interativo do Perseus. Funciona sem agente e sem chave de API:
 * cada linha escrita é executada como se fosse um comando da CLI.
 */
final class Shell {

    private static final String BRAND = "perseus";
    private static final String YELLOW = "\u001B[33m";
    private static final String RESET = "\u001B[0m";

    private final CommandLine commandLine;
    private final BufferedReader in;
    private final PrintWriter out;
    private final PrintWriter err;
    private final boolean color;

    Shell(CommandLine commandLine, BufferedReader in, PrintWriter out, PrintWriter err, boolean color) {
        this.commandLine = commandLine;
        this.in = in;
        this.out = out;
        this.err = err;
        this.color = color;
    }

    /**
     * Lê e executa comandos até o utilizador escrever {@code exit} ou {@code quit}, ou terminar a entrada.
     *
     * @return 0 se terminou normalmente, 1 se falhou a ler o terminal
     */
    int run() {
        String version = commandLine.getCommandSpec().version()[0];
        out.println(version.replace(BRAND, brand())
                + ". Escreve 'help' para ver os comandos e 'exit' para sair.");
        try {
            while (true) {
                out.print(brand() + "> ");
                out.flush();
                String line = in.readLine();
                if (line == null) {
                    out.println();
                    return 0;
                }
                String text = line.strip();
                if ("exit".equals(text) || "quit".equals(text)) {
                    return 0;
                }
                if (!text.isEmpty()) {
                    commandLine.execute(ArgSplitter.split(text));
                }
            }
        } catch (IOException e) {
            err.println("Erro ao ler o terminal: " + e.getMessage());
            return 1;
        }
    }

    /** A palavra "perseus", a amarelo se a cor estiver ativa. */
    private String brand() {
        if (color) {
            return YELLOW + BRAND + RESET;
        }
        return BRAND;
    }
}

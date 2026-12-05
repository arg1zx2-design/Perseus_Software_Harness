package pt.fc.harness.cli;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.Set;
import picocli.CommandLine;

/**
 * Terminal interativo do Perseus. Funciona sem agente e sem chave de API:
 * cada linha escrita é executada como se fosse um comando da CLI.
 */
final class Shell {

    private static final String BRAND = "perseus";
    private static final String YELLOW = "\u001B[33m";
    private static final String RESET = "\u001B[0m";

    /** Palavras que fecham o terminal interativo ({@code quit} mantém-se por compatibilidade). */
    static final Set<String> EXIT_WORDS = Set.of("exit", "q", "quit");

    private final CommandLine commandLine;
    private final LineSource lines;
    private final PrintWriter out;
    private final PrintWriter err;
    private final boolean color;

    Shell(CommandLine commandLine, LineSource lines, PrintWriter out, PrintWriter err, boolean color) {
        this.commandLine = commandLine;
        this.lines = lines;
        this.out = out;
        this.err = err;
        this.color = color;
    }

    /**
     * Lê e executa comandos até o utilizador escrever {@code exit} ou {@code q}, ou terminar a entrada.
     *
     * @return 0 se terminou normalmente, 1 se falhou a ler o terminal
     */
    int run() {
        out.println(brand() + " " + VersionProvider.current()
                + ". Escreve 'help' para ver os comandos e 'exit' ou 'q' para sair.");
        try {
            while (true) {
                String line = lines.readLine(brand() + "> ");
                if (line == null) {
                    out.println();
                    return 0;
                }
                String text = line.strip();
                if (EXIT_WORDS.contains(text)) {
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

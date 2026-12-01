package pt.fc.harness.cli;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import picocli.CommandLine;

/**
 * Ponto de entrada do Perseus.
 */
public final class Main {

    private Main() {
    }

    /**
     * Arranca o Perseus e termina o processo com o código de saída do comando.
     *
     * @param args argumentos da linha de comandos
     */
    public static void main(String[] args) {
        PrintWriter out = new PrintWriter(new OutputStreamWriter(System.out, StandardCharsets.UTF_8), true);
        PrintWriter err = new PrintWriter(new OutputStreamWriter(System.err, StandardCharsets.UTF_8), true);
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        System.exit(run(args, in, out, err));
    }

    /**
     * Executa o Perseus sem terminar o processo (separado do {@code main} para poder ser testado).
     * Sem argumentos abre o terminal interativo; com argumentos executa um único comando.
     *
     * @param args argumentos da linha de comandos
     * @param in origem das linhas escritas no terminal interativo
     * @param out destino da saída normal
     * @param err destino das mensagens de erro
     * @return código de saída: 0 em sucesso, 2 para uso incorreto
     */
    static int run(String[] args, BufferedReader in, PrintWriter out, PrintWriter err) {
        CommandLine cmd = new CommandLine(new PerseusCommand());
        cmd.setOut(out);
        cmd.setErr(err);
        if (args.length == 0) {
            return new Shell(cmd, in, out, err).run();
        }
        return cmd.execute(args);
    }
}

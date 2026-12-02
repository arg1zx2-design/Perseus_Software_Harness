package pt.fc.harness.cli;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import picocli.CommandLine;
import pt.fc.harness.exec.SystemProcessRunner;
import pt.fc.harness.project.PerseusHome;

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
        boolean interactive = System.console() != null;
        boolean color = colorAllowed(interactive, System.getenv("NO_COLOR"));
        PerseusHome home = PerseusHome.detect(System.getenv("PERSEUS_HOME"), Path.of(""));
        Path mavenCache = Path.of(System.getProperty("user.home"), ".cache", "perseus", "m2");
        Context context = new Context(home, new SystemProcessRunner(), System.getenv(), mavenCache);
        System.exit(run(args, new Io(in, out, err, interactive, color), context));
    }

    /**
     * Decide se se usam cores: só num terminal real e se a variável NO_COLOR não estiver definida.
     *
     * @param interactive {@code true} se o Perseus está ligado a um terminal
     * @param noColor valor da variável de ambiente NO_COLOR (ou {@code null})
     * @return {@code true} se podem usar-se cores
     */
    static boolean colorAllowed(boolean interactive, String noColor) {
        return interactive && (noColor == null || noColor.isEmpty());
    }

    /**
     * Executa o Perseus sem terminar o processo (separado do {@code main} para poder ser testado).
     * Sem argumentos abre o terminal interativo; com argumentos executa um único comando.
     *
     * @param args argumentos da linha de comandos
     * @param io entrada, saídas e características do terminal
     * @param context dependências dos comandos (localização, processos, ambiente)
     * @return código de saída do comando (0 em sucesso; ver a ajuda de cada comando)
     */
    static int run(String[] args, Io io, Context context) {
        CommandLine cmd = new CommandLine(new PerseusCommand());
        cmd.addSubcommand(new NewCommand(context.home(), context.runner(), io.in(), io.interactive()));
        cmd.addSubcommand(new CheckCommand(context));
        cmd.addSubcommand(new DoctorCommand(context, Runtime.version().feature()));
        cmd.addSubcommand(new AgentCommand(context, io.in(), io.interactive()));
        // setOut/setErr depois de registar os subcomandos, para se aplicarem também a eles.
        cmd.setOut(io.out());
        cmd.setErr(io.err());
        if (args.length == 0) {
            return new Shell(cmd, io.in(), io.out(), io.err(), io.color()).run();
        }
        return cmd.execute(args);
    }

    /**
     * Entrada e saídas do Perseus, agrupadas para não passar cinco parâmetros soltos.
     *
     * @param in origem das linhas escritas pelo utilizador
     * @param out destino da saída normal
     * @param err destino das mensagens de erro
     * @param interactive {@code true} se há um terminal real (permite fazer perguntas)
     * @param color {@code true} para mostrar o nome "perseus" a amarelo no terminal interativo
     */
    record Io(BufferedReader in, PrintWriter out, PrintWriter err, boolean interactive, boolean color) {
    }
}

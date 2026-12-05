package pt.fc.harness.cli;

import java.io.PrintWriter;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Help;
import picocli.CommandLine.IHelpCommandInitializable2;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Parameters;

/**
 * Comando {@code help} em português. Substitui o do picocli, cujos textos (incluindo o nome do
 * parâmetro {@code COMMAND}) estão fixos em inglês.
 */
@Command(
        name = "help",
        helpCommand = true,
        description = {
            "Mostra a lista de comandos ou a ajuda de um comando.",
            "Sem COMANDO mostra todos os comandos; com um COMANDO (ex.: help new) mostra a ajuda dele."})
final class AjudaCommand implements IHelpCommandInitializable2, Runnable {

    @Option(names = {"-h", "--help"}, usageHelp = true, description = "Mostra esta ajuda e termina.")
    private boolean helpRequested;

    @Parameters(paramLabel = "COMANDO", arity = "0..1", description = "Comando cuja ajuda deve ser mostrada.")
    private String command;

    private CommandLine self;
    private Help.ColorScheme colors;
    private PrintWriter out;

    @Override
    public void init(CommandLine helpCommandLine, Help.ColorScheme colorScheme, PrintWriter outWriter,
            PrintWriter errWriter) {
        this.self = helpCommandLine;
        this.colors = colorScheme;
        this.out = outWriter;
    }

    @Override
    public void run() {
        CommandLine parent = self.getParent();
        if (command == null) {
            parent.usage(out, colors);
            return;
        }
        CommandLine target = parent.getSubcommands().get(command);
        if (target == null) {
            throw new ParameterException(self, "Comando desconhecido: '" + command + "'.");
        }
        target.usage(out, colors);
    }
}

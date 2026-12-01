package pt.fc.harness.cli;

import picocli.CommandLine.Command;
import picocli.CommandLine.HelpCommand;

/**
 * Comando raiz do Perseus. Cada funcionalidade é um subcomando registado aqui.
 */
@Command(
        name = "perseus",
        mixinStandardHelpOptions = true,
        version = "perseus 0.1.0",
        description = "Perseus: harness de engenharia de software para projetos Java.",
        subcommands = {HelpCommand.class})
public class PerseusCommand {
}

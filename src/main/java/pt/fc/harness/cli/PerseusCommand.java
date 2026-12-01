package pt.fc.harness.cli;

import picocli.CommandLine.Command;
import picocli.CommandLine.HelpCommand;

/**
 * Comando raiz do Perseus. Os subcomandos com dependências (como {@code new}) são registados em
 * {@link Main#run}; aqui fica apenas o {@code help}.
 */
@Command(
        name = "perseus",
        mixinStandardHelpOptions = true,
        versionProvider = VersionProvider.class,
        description = "Perseus: harness de engenharia de software para projetos Java.",
        subcommands = {HelpCommand.class})
public class PerseusCommand {
}

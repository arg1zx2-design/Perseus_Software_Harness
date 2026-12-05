package pt.fc.harness.cli;

import picocli.CommandLine.Command;

/**
 * Comando raiz do Perseus. Os subcomandos com dependências (como {@code new}) são registados em
 * {@link Main#run}; aqui fica apenas o {@code help}.
 * Os textos da ajuda gerados pelo picocli são traduzidos em {@code Ajuda.properties}.
 */
@Command(
        name = "perseus",
        mixinStandardHelpOptions = true,
        versionProvider = VersionProvider.class,
        resourceBundle = "pt.fc.harness.cli.Ajuda",
        description = "Perseus: harness de engenharia de software para projetos Java.",
        subcommands = {AjudaCommand.class})
public class PerseusCommand {
}

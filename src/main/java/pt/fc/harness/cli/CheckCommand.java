package pt.fc.harness.cli;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Parameters;
import picocli.CommandLine.Spec;
import pt.fc.harness.quality.CheckReport;
import pt.fc.harness.quality.DockerException;

/**
 * Comando {@code check}: corre todas as verificações de qualidade do projeto dentro do Docker.
 */
@Command(
        name = "check",
        mixinStandardHelpOptions = true,
        description = {
            "Verifica a qualidade de um projeto dentro de Docker.",
            "Compilação, testes (JUnit), cobertura (JaCoCo), estilo (Checkstyle) e bugs prováveis (SpotBugs).",
            "Códigos de saída: 0 passou, 1 falhou, 2 uso incorreto, 3 problema com o Docker."})
final class CheckCommand implements Callable<Integer> {

    static final int EXIT_PASSED = 0;
    static final int EXIT_FAILED = 1;
    static final int EXIT_USAGE = 2;
    static final int EXIT_DOCKER = 3;

    @Spec
    private CommandSpec spec;

    @Parameters(index = "0", paramLabel = "PROJETO", description = "Pasta do projeto a verificar.")
    private Path project;

    private final Context context;

    CheckCommand(Context context) {
        this.context = context;
    }

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        CheckReport report;
        try {
            report = context.qualityChecker().check(project, message -> {
                out.println("» " + message);
                out.flush();
            });
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            return EXIT_USAGE;
        } catch (IllegalStateException | DockerException e) {
            err.println(e.getMessage());
            err.println("Corre 'perseus doctor' para diagnosticar o ambiente.");
            return EXIT_DOCKER;
        } catch (IOException e) {
            err.println("Erro ao executar o Docker: " + e.getMessage());
            return EXIT_DOCKER;
        }
        out.println();
        out.println("Verificação de " + project.toAbsolutePath().normalize());
        out.print(report.format());
        out.println("Relatórios detalhados em target/ (ex.: target/site/jacoco/index.html).");
        return report.passed() ? EXIT_PASSED : EXIT_FAILED;
    }
}

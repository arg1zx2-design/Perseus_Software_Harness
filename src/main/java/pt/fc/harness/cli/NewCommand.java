package pt.fc.harness.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.util.concurrent.Callable;
import picocli.CommandLine.Command;
import picocli.CommandLine.Model.CommandSpec;
import picocli.CommandLine.Option;
import picocli.CommandLine.ParameterException;
import picocli.CommandLine.Spec;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.exec.ProcessRunner;
import pt.fc.harness.git.GitClient;
import pt.fc.harness.project.PerseusHome;
import pt.fc.harness.project.ProjectGenerator;
import pt.fc.harness.project.ProjectSpec;

/**
 * Comando {@code new}: cria um projeto Java a partir do template, inicializa o Git e,
 * se o utilizador confirmar, cria o commit inicial.
 */
@Command(
        name = "new",
        mixinStandardHelpOptions = true,
        description = "Cria um projeto Java (Maven, JUnit 5, JaCoCo, Checkstyle, SpotBugs) a partir do template.")
final class NewCommand implements Callable<Integer> {

    static final String INITIAL_COMMIT_MESSAGE = "chore: projeto gerado pelo Perseus";
    private static final int EXIT_OK = 0;
    private static final int EXIT_ERROR = 1;

    @Spec
    private CommandSpec spec;

    @Option(names = "--name", required = true, paramLabel = "NOME",
            description = "Nome do projeto e da pasta criada (ex.: ProjetoTeste).")
    private String name;

    @Option(names = "--group-id", defaultValue = "com.example", paramLabel = "GROUP_ID",
            description = "groupId Maven; o pacote base será GROUP_ID.<nome> (omissão: ${DEFAULT-VALUE}).")
    private String groupId;

    @Option(names = "--dir", defaultValue = "workspace", paramLabel = "PASTA",
            description = "Pasta onde o projeto é criado (omissão: ${DEFAULT-VALUE}).")
    private Path dir;

    private final PerseusHome home;
    private final ProcessRunner runner;
    private final BufferedReader in;
    private final boolean interactive;

    NewCommand(PerseusHome home, ProcessRunner runner, BufferedReader in, boolean interactive) {
        this.home = home;
        this.runner = runner;
        this.in = in;
        this.interactive = interactive;
    }

    @Override
    public Integer call() {
        PrintWriter out = spec.commandLine().getOut();
        PrintWriter err = spec.commandLine().getErr();
        ProjectSpec project;
        try {
            project = ProjectSpec.of(name, groupId);
        } catch (IllegalArgumentException e) {
            throw new ParameterException(spec.commandLine(), e.getMessage(), e);
        }
        Path projectDir;
        try {
            projectDir = new ProjectGenerator(home.templateDir()).generate(project, dir);
        } catch (FileAlreadyExistsException e) {
            err.println("Já existe uma pasta com esse nome: " + e.getFile());
            return EXIT_ERROR;
        } catch (IOException | IllegalStateException e) {
            err.println("Não foi possível criar o projeto: " + e.getMessage());
            return EXIT_ERROR;
        }
        out.println("Projeto criado em " + projectDir);
        out.println("  groupId:    " + project.groupId());
        out.println("  artifactId: " + project.artifactId());
        out.println("  pacote:     " + project.packageName());
        setUpGit(projectDir, out, err);
        return EXIT_OK;
    }

    /** Falhas do Git não anulam o projeto criado: apenas são comunicadas. */
    private void setUpGit(Path projectDir, PrintWriter out, PrintWriter err) {
        GitClient git = new GitClient(runner);
        try {
            ProcessResult init = git.init(projectDir);
            if (!init.succeeded()) {
                err.println("Aviso: o git init falhou; o projeto foi criado sem repositório.\n" + init.output());
                return;
            }
            out.println("Repositório Git inicializado (ramo main).");
            if (!interactive) {
                out.println("Sem terminal interativo: o commit inicial não foi criado. Para o criar:");
                out.println("  cd " + projectDir + " && git add --all && git commit -m \""
                        + INITIAL_COMMIT_MESSAGE + "\"");
                return;
            }
            if (Confirmation.ask("Criar o commit inicial \"" + INITIAL_COMMIT_MESSAGE + "\"?", in, out)) {
                ProcessResult commit = git.commitAll(projectDir, INITIAL_COMMIT_MESSAGE);
                if (commit.succeeded()) {
                    out.println("Commit inicial criado.");
                } else {
                    err.println("Aviso: o commit falhou (a identidade Git está configurada?"
                            + " git config --global user.name / user.email).\n" + commit.output());
                }
            } else {
                out.println("Commit inicial não criado.");
            }
        } catch (IOException e) {
            err.println("Aviso: não foi possível executar o git (" + e.getMessage()
                    + "); o projeto foi criado sem repositório.");
        }
    }
}

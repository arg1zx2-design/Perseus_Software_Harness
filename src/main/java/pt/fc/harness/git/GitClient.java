package pt.fc.harness.git;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.exec.ProcessRunner;

/**
 * Operações Git usadas pelo Perseus, executadas com o git instalado no sistema.
 * Cada operação é uma lista fixa de argumentos; nada é passado a uma shell.
 */
public final class GitClient {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private final ProcessRunner runner;

    /**
     * Cria o cliente.
     *
     * @param runner executor de processos
     */
    public GitClient(ProcessRunner runner) {
        this.runner = runner;
    }

    /**
     * Cria um repositório Git com o ramo inicial {@code main}.
     *
     * @param dir pasta do projeto
     * @return o resultado do {@code git init}
     * @throws IOException se o git não estiver instalado
     */
    public ProcessResult init(Path dir) throws IOException {
        return git(dir, "init", "--initial-branch=main");
    }

    /**
     * Adiciona todos os ficheiros e cria um commit com a identidade Git do utilizador.
     *
     * @param dir pasta do projeto
     * @param message mensagem do commit
     * @return o resultado do {@code git add} se falhar, senão o do {@code git commit}
     * @throws IOException se o git não estiver instalado
     */
    public ProcessResult commitAll(Path dir, String message) throws IOException {
        ProcessResult add = git(dir, "add", "--all");
        if (!add.succeeded()) {
            return add;
        }
        return git(dir, "commit", "--message", message);
    }

    private ProcessResult git(Path dir, String... args) throws IOException {
        List<String> command = new ArrayList<>();
        command.add("git");
        command.addAll(List.of(args));
        return runner.run(command, dir, TIMEOUT);
    }
}

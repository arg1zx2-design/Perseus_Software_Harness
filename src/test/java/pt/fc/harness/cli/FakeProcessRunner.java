package pt.fc.harness.cli;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.exec.ProcessRunner;

/** Executor falso: regista os comandos pedidos e responde sempre com sucesso, sem executar nada. */
final class FakeProcessRunner implements ProcessRunner {

    final List<List<String>> commands = new ArrayList<>();

    @Override
    public ProcessResult run(List<String> command, Path workDir, Duration timeout) {
        commands.add(List.copyOf(command));
        return new ProcessResult(0, "", false);
    }
}

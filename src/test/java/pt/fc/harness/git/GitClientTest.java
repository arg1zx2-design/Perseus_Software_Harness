package pt.fc.harness.git;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import pt.fc.harness.exec.ProcessResult;

class GitClientTest {

    private final List<List<String>> commands = new ArrayList<>();
    private final Path dir = Path.of("projeto");

    private GitClient clientReturning(int addExitCode) {
        return new GitClient((command, workDir, timeout) -> {
            commands.add(command);
            assertEquals(dir, workDir);
            int code = command.contains("add") ? addExitCode : 0;
            return new ProcessResult(code, "", false);
        });
    }

    @Test
    void initUsesMainBranch() throws IOException {
        clientReturning(0).init(dir);
        assertEquals(List.of(List.of("git", "init", "--initial-branch=main")), commands);
    }

    @Test
    void commitAllAddsThenCommitsWithMessageAsSingleArgument() throws IOException {
        clientReturning(0).commitAll(dir, "mensagem com espaços; e símbolos");
        assertEquals(List.of(
                List.of("git", "add", "--all"),
                List.of("git", "commit", "--message", "mensagem com espaços; e símbolos")), commands);
    }

    @Test
    void commitIsSkippedWhenAddFails() throws IOException {
        ProcessResult result = clientReturning(1).commitAll(dir, "x");
        assertFalse(result.succeeded());
        assertEquals(1, commands.size());
    }
}

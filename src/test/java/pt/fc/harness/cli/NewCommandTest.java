package pt.fc.harness.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.exec.ProcessRunner;
import pt.fc.harness.project.PerseusHome;

/** Testa o comando new através de {@link Main#run}, com o template real e um git falso. */
class NewCommandTest {

    private static final int EXIT_OK = 0;
    private static final int EXIT_ERROR = 1;
    private static final int EXIT_USAGE = 2;

    @TempDir
    Path workspace;

    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();
    private final FakeProcessRunner git = new FakeProcessRunner();

    private int run(String input, boolean interactive, ProcessRunner runner, String... args) {
        Main.Io io = new Main.Io(new BufferedReader(new StringReader(input)), new PrintWriter(out),
                new PrintWriter(err), interactive, false);
        return Main.run(args, io, context(PerseusHome.detect(null, Path.of("")), runner));
    }

    private Context context(PerseusHome home, ProcessRunner runner) {
        return new Context(home, runner, Map.of(), workspace.resolve("m2"));
    }

    private int runNew(String input, boolean interactive, String... extraArgs) {
        String[] base = {"new", "--name", "ProjetoTeste", "--group-id", "pt.exemplo", "--dir", workspace.toString()};
        String[] args = new String[base.length + extraArgs.length];
        System.arraycopy(base, 0, args, 0, base.length);
        System.arraycopy(extraArgs, 0, args, base.length, extraArgs.length);
        return run(input, interactive, git, args);
    }

    @Test
    void createsParameterizedProjectAndInitializesGit() {
        assertEquals(EXIT_OK, runNew("", false));
        Path project = workspace.resolve("ProjetoTeste");
        assertTrue(Files.isRegularFile(project.resolve("src/main/java/pt/exemplo/projetoteste/App.java")));
        assertTrue(out.toString().contains("projeto-teste"));
        assertEquals(List.of("git", "init", "--initial-branch=main"), git.commands.get(0));
    }

    @Test
    void nonInteractiveRunDoesNotCommit() {
        assertEquals(EXIT_OK, runNew("", false));
        assertEquals(1, git.commands.size());
        assertTrue(out.toString().contains("o commit inicial não foi criado"));
    }

    @Test
    void interactiveYesCreatesInitialCommit() {
        assertEquals(EXIT_OK, runNew("s\n", true));
        assertEquals(List.of("git", "add", "--all"), git.commands.get(1));
        assertEquals(List.of("git", "commit", "--message", NewCommand.INITIAL_COMMIT_MESSAGE), git.commands.get(2));
        assertTrue(out.toString().contains("Commit inicial criado."));
    }

    @Test
    void interactiveDefaultAnswerIsNo() {
        assertEquals(EXIT_OK, runNew("\n", true));
        assertEquals(1, git.commands.size());
        assertTrue(out.toString().contains("Commit inicial não criado."));
    }

    @Test
    void failedCommitIsReportedButProjectStays() {
        ProcessRunner failingCommit = (command, dir, timeout) -> command.contains("commit")
                ? new ProcessResult(128, "Please tell me who you are", false)
                : new ProcessResult(0, "", false);
        assertEquals(EXIT_OK, run("s\n", true, failingCommit,
                "new", "--name", "Demo", "--dir", workspace.toString()));
        assertTrue(err.toString().contains("o commit falhou"));
        assertTrue(Files.isDirectory(workspace.resolve("Demo")));
    }

    @Test
    void missingGitStillCreatesProject() {
        ProcessRunner noGit = new ProcessRunner() {
            @Override
            public ProcessResult run(List<String> command, Path workDir, Duration timeout) throws IOException {
                throw new IOException("Cannot run program \"git\"");
            }
        };
        assertEquals(EXIT_OK, run("", false, noGit, "new", "--name", "Demo", "--dir", workspace.toString()));
        assertTrue(err.toString().contains("sem repositório"));
        assertTrue(Files.isDirectory(workspace.resolve("Demo")));
    }

    @Test
    void failedGitInitIsReported() {
        ProcessRunner failingInit = (command, dir, timeout) -> new ProcessResult(1, "erro", false);
        assertEquals(EXIT_OK, run("", false, failingInit, "new", "--name", "Demo", "--dir", workspace.toString()));
        assertTrue(err.toString().contains("git init falhou"));
    }

    @Test
    void existingProjectIsAnError() {
        assertEquals(EXIT_OK, runNew("", false));
        assertEquals(EXIT_ERROR, runNew("", false));
        assertTrue(err.toString().contains("Já existe"));
    }

    @Test
    void invalidNameIsUsageError() {
        assertEquals(EXIT_USAGE, run("", false, git, "new", "--name", "1projeto", "--dir", workspace.toString()));
        assertTrue(err.toString().contains("Nome inválido"));
        assertFalse(Files.exists(workspace.resolve("1projeto")));
    }

    @Test
    void invalidGroupIdIsUsageError() {
        assertEquals(EXIT_USAGE, run("", false, git,
                "new", "--name", "Demo", "--group-id", "pt.class", "--dir", workspace.toString()));
        assertTrue(err.toString().contains("groupId inválido"));
    }

    @Test
    void missingNameIsUsageError() {
        assertEquals(EXIT_USAGE, run("", false, git, "new"));
    }

    @Test
    void missingTemplateIsAnError() {
        Main.Io io = new Main.Io(new BufferedReader(new StringReader("")), new PrintWriter(out),
                new PrintWriter(err), false, false);
        PerseusHome wrongHome = PerseusHome.detect(workspace.toString(), Path.of(""));
        assertEquals(EXIT_ERROR, Main.run(new String[] {"new", "--name", "Demo", "--dir", workspace.toString()},
                io, context(wrongHome, git)));
        assertTrue(err.toString().contains("Template não encontrado"));
    }
}

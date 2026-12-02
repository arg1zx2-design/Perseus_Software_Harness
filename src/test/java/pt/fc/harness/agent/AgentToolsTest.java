package pt.fc.harness.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static pt.fc.harness.agent.FakeModel.args;
import static pt.fc.harness.exec.ScriptedProcessRunner.failed;
import static pt.fc.harness.exec.ScriptedProcessRunner.ok;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pt.fc.harness.exec.ScriptedProcessRunner;
import pt.fc.harness.quality.DockerMavenRunner;
import pt.fc.harness.quality.QualityChecker;

class AgentToolsTest {

    @TempDir
    Path temp;

    private Path project;
    private final List<String> questions = new ArrayList<>();
    private final List<String> progress = new ArrayList<>();
    private boolean answer;
    private ScriptedProcessRunner runner;

    @BeforeEach
    void setUp() throws IOException {
        project = Files.createDirectories(temp.resolve("projeto"));
        Files.writeString(project.resolve("pom.xml"), "<project/>\n");
        Files.createDirectories(project.resolve("src/main/java"));
        Files.writeString(project.resolve("src/main/java/App.java"), "class App {\n}\n");
        Files.createDirectories(project.resolve(".git"));
        Files.createDirectories(project.resolve("target/classes"));
        runner = fakeDocker();
    }

    /** git e Docker simulados: o "mvn" escreve um relatório de testes que passa. */
    private ScriptedProcessRunner fakeDocker() {
        return new ScriptedProcessRunner((command, dir) -> {
            if (command.get(0).equals("git")) {
                return command.get(1).equals("status") ? ok("## main\n M pom.xml\n") : ok("");
            }
            if (command.contains("inspect") || command.contains("version")) {
                return ok("29.1.3");
            }
            if (command.contains("mvn")) {
                try {
                    Path reports = Files.createDirectories(dir.resolve("target/surefire-reports"));
                    Files.writeString(reports.resolve("TEST-AppTest.xml"),
                            "<testsuite tests=\"2\" failures=\"0\" errors=\"0\" skipped=\"0\"/>");
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
                return ok("[INFO] BUILD SUCCESS");
            }
            return failed("inesperado");
        });
    }

    private AgentTools tools() throws IOException {
        Path dockerDir = Files.createDirectories(temp.resolve("docker"));
        Files.writeString(dockerDir.resolve("Dockerfile"), "FROM exemplo\n");
        QualityChecker checker = new QualityChecker(new DockerMavenRunner(runner, dockerDir, temp.resolve("m2")));
        return new AgentTools(new PathGuard(project), runner, () -> checker, question -> {
            questions.add(question);
            return answer;
        }, progress::add);
    }

    private AgentTools.Result run(String tool, JsonObject arguments) throws IOException {
        return tools().execute(tool, arguments);
    }

    @Test
    void declaresExactlyTheSevenTools() {
        Set<String> names = new TreeSet<>();
        for (JsonElement tool : AgentTools.declarations()) {
            JsonObject object = tool.getAsJsonObject();
            assertEquals("function", object.get("type").getAsString());
            assertEquals("object", object.getAsJsonObject("parameters").get("type").getAsString());
            names.add(object.get("name").getAsString());
        }
        assertEquals(Set.of("list_files", "read_file", "write_file", "run_tests", "run_checks", "git_status",
                "git_diff"), names);
    }

    @Test
    void writeFileDeclaresBothRequiredArguments() {
        for (JsonElement tool : AgentTools.declarations()) {
            JsonObject object = tool.getAsJsonObject();
            if (object.get("name").getAsString().equals("write_file")) {
                JsonArray required = object.getAsJsonObject("parameters").getAsJsonArray("required");
                assertEquals(2, required.size());
            }
        }
    }

    @Test
    void listFilesSkipsProtectedFolders() throws IOException {
        AgentTools.Result result = run("list_files", new JsonObject());
        assertFalse(result.error());
        assertTrue(result.text().contains("pom.xml"));
        assertTrue(result.text().contains("src/main/java/App.java"));
        assertFalse(result.text().contains(".git"));
        assertFalse(result.text().contains("target"));
    }

    @Test
    void listFilesMarksSymbolicLinks() throws IOException {
        Files.createSymbolicLink(project.resolve("atalho"), temp);
        assertTrue(run("list_files", args("path", ".")).text().contains("atalho (link simbólico, inacessível)"));
    }

    @Test
    void listFilesOfASubfolder() throws IOException {
        AgentTools.Result result = run("list_files", args("path", "src"));
        assertTrue(result.text().contains("src/main/java/App.java"));
        assertFalse(result.text().contains("pom.xml"));
        assertTrue(run("list_files", args("path", "pom.xml")).error());
    }

    @Test
    void readFileReturnsTheContent() throws IOException {
        AgentTools.Result result = run("read_file", args("path", "src/main/java/App.java"));
        assertFalse(result.error());
        assertEquals("class App {\n}\n", result.text());
    }

    @Test
    void readFileRejectsTraversalAndSecrets() throws IOException {
        Files.writeString(project.resolve(".env"), "GEMINI_API_KEY=VALOR-SECRETO-XYZ");
        assertTrue(run("read_file", args("path", "../projeto/../../etc/passwd")).text().contains("fora da pasta"));
        AgentTools.Result secret = run("read_file", args("path", ".env"));
        assertTrue(secret.error());
        assertFalse(secret.text().contains("VALOR-SECRETO-XYZ"));
    }

    @Test
    void readFileRejectsLargeAndBinaryFiles() throws IOException {
        Files.writeString(project.resolve("grande.txt"), "x".repeat(AgentTools.MAX_READ_BYTES + 1));
        Files.write(project.resolve("imagem.bin"), new byte[] {(byte) 0xFF, (byte) 0xFE, 0, 1});
        assertTrue(run("read_file", args("path", "grande.txt")).text().contains("demasiado grande"));
        assertTrue(run("read_file", args("path", "imagem.bin")).text().contains("não é texto"));
    }

    @Test
    void argumentsAreValidated() throws IOException {
        assertTrue(run("read_file", new JsonObject()).text().contains("falta o argumento 'path'"));
        assertTrue(run("read_file", args("path", "pom.xml", "extra", "x")).text().contains("argumento desconhecido"));
        JsonObject number = new JsonObject();
        number.addProperty("path", 3);
        assertTrue(run("read_file", number).text().contains("tem de ser texto"));
        assertTrue(run("git_status", args("path", "x")).error());
    }

    @Test
    void unknownToolIsAnErrorForTheModel() throws IOException {
        AgentTools.Result result = run("run_shell", args("command", "rm -rf /"));
        assertTrue(result.error());
        assertTrue(result.text().contains("Ferramenta desconhecida"));
    }

    @Test
    void writeFileAsksForApprovalAndShowsTheDiff() throws IOException {
        answer = true;
        AgentTools.Result result = run("write_file", args("path", "src/main/java/App.java",
                "content", "class App {\n    int x;\n}\n"));

        assertFalse(result.error(), result.text());
        assertEquals("class App {\n    int x;\n}\n", Files.readString(project.resolve("src/main/java/App.java")));
        assertEquals(1, questions.size());
        assertTrue(questions.get(0).contains("alterar o ficheiro src/main/java/App.java"));
        assertTrue(questions.get(0).contains("+     int x;"));
    }

    @Test
    void refusedWriteChangesNothing() throws IOException {
        answer = false;
        AgentTools.Result result = run("write_file", args("path", "Novo.java", "content", "class Novo {}\n"));
        assertTrue(result.error());
        assertTrue(result.text().contains("recusou"));
        assertFalse(Files.exists(project.resolve("Novo.java")));
    }

    @Test
    void writeFileCreatesFoldersInsideTheProject() throws IOException {
        answer = true;
        assertFalse(run("write_file", args("path", "src/test/java/NovoTest.java", "content", "x\n")).error());
        assertTrue(Files.isRegularFile(project.resolve("src/test/java/NovoTest.java")));
        assertTrue(questions.get(0).contains("criar o ficheiro"));
    }

    @Test
    void writeFileNeverTouchesProtectedPaths() throws IOException {
        answer = true;
        assertTrue(run("write_file", args("path", ".git/hooks/pre-commit", "content", "rm -rf ~")).error());
        assertTrue(run("write_file", args("path", "../fora.txt", "content", "x")).error());
        assertTrue(run("write_file", args("path", ".", "content", "x")).error());
        assertTrue(run("write_file", args("path", "src", "content", "x")).error());
        assertFalse(Files.exists(project.resolve(".git/hooks/pre-commit")));
        assertFalse(Files.exists(temp.resolve("fora.txt")));
        assertTrue(questions.isEmpty(), "pedidos inválidos são recusados antes de perguntar ao utilizador");
    }

    @Test
    void writeFileThroughASymbolicLinkIsRejected() throws IOException {
        answer = true;
        Path outside = Files.writeString(temp.resolve("fora.txt"), "original");
        Files.createSymbolicLink(project.resolve("link.txt"), outside);
        assertTrue(run("write_file", args("path", "link.txt", "content", "alterado")).error());
        assertEquals("original", Files.readString(outside));
    }

    @Test
    void writeFileRejectsHugeContent() throws IOException {
        answer = true;
        assertTrue(run("write_file", args("path", "a.txt", "content", "x".repeat(AgentTools.MAX_WRITE_CHARS + 1)))
                .text().contains("demasiado grande"));
    }

    @Test
    void runTestsUsesDockerAndReportsTheTests() throws IOException {
        AgentTools.Result result = run("run_tests", new JsonObject());
        assertFalse(result.error(), result.text());
        assertTrue(result.text().contains("Testes (JUnit)"));
        assertTrue(result.text().contains("Resultado: PASSOU"));
        List<String> docker = runner.find("docker", "run");
        assertTrue(docker.containsAll(List.of("clean", "test", "-Dcheckstyle.skip=true")));
    }

    @Test
    void runChecksRunsTheFullVerify() throws IOException {
        AgentTools.Result result = run("run_checks", new JsonObject());
        assertTrue(result.text().contains("Estilo (Checkstyle)"));
        assertTrue(runner.find("docker", "run").contains("verify"));
    }

    @Test
    void dockerProblemsAreReportedToTheModel() throws IOException {
        runner = new ScriptedProcessRunner((c, d) -> failed("daemon parado"));
        AgentTools.Result result = run("run_checks", new JsonObject());
        assertTrue(result.error());
        assertTrue(result.text().contains("Docker"));
    }

    @Test
    void gitStatusAndDiffAreReadOnlyFixedCommands() throws IOException {
        assertTrue(run("git_status", new JsonObject()).text().contains("M pom.xml"));
        assertEquals(List.of("git", "status", "--short", "--branch"), runner.find("git", "status"));

        AgentTools.Result diff = run("git_diff", args("path", "src/../pom.xml"));
        assertTrue(diff.text().contains("sem alterações"));
        assertEquals(List.of("git", "diff", "--no-ext-diff", "--no-textconv", "--no-color", "--", "pom.xml"),
                runner.find("git", "diff"));
        assertTrue(run("git_diff", args("path", "../x")).error());
    }

    @Test
    void gitFailureIsReported() throws IOException {
        runner = new ScriptedProcessRunner((c, d) -> failed("fatal: not a git repository"));
        AgentTools.Result result = run("git_status", new JsonObject());
        assertTrue(result.error());
        assertTrue(result.text().contains("not a git repository"));
    }

    @Test
    void longResultsAreTruncated() throws IOException {
        Files.writeString(project.resolve("longo.txt"), "y".repeat(AgentTools.MAX_RESULT_CHARS + 50));
        AgentTools.Result result = run("read_file", args("path", "longo.txt"));
        assertTrue(result.text().contains("resultado cortado"));
        assertTrue(result.text().length() < AgentTools.MAX_RESULT_CHARS + 100);
    }
}

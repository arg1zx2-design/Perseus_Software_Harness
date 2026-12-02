package pt.fc.harness.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static pt.fc.harness.agent.FakeModel.args;
import static pt.fc.harness.agent.FakeModel.call;
import static pt.fc.harness.agent.FakeModel.text;

import com.google.gson.JsonObject;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pt.fc.harness.agent.FakeModel;
import pt.fc.harness.agent.GeminiSettings;
import pt.fc.harness.agent.QuotaExceededException;
import pt.fc.harness.exec.ScriptedProcessRunner;
import pt.fc.harness.project.PerseusHome;

/** Testa o comando agent pela CLI, com o modelo falso: nenhum teste precisa de uma chave real. */
class AgentCommandTest {

    private static final Map<String, String> KEY = Map.of("GEMINI_API_KEY", "chave-falsa");

    @TempDir
    Path temp;

    private Path project;
    private final FakeModel model = new FakeModel();
    private final List<GeminiSettings> created = new ArrayList<>();
    private final StringWriter out = new StringWriter();
    private final StringWriter err = new StringWriter();

    @BeforeEach
    void setUp() throws IOException {
        project = Files.createDirectories(temp.resolve("projeto"));
        Files.writeString(project.resolve("pom.xml"), "<project/>\n");
    }

    private int run(Map<String, String> env, String input, boolean interactive, String... args) {
        Main.Io io = new Main.Io(new BufferedReader(new StringReader(input)), new PrintWriter(out),
                new PrintWriter(err), interactive, false);
        Context context = new Context(PerseusHome.detect(null, Path.of("")),
                new ScriptedProcessRunner((c, d) -> ScriptedProcessRunner.ok("")), env, temp.resolve("m2"),
                settings -> {
                    created.add(settings);
                    return model;
                });
        return Main.run(args, io, context);
    }

    @Test
    void completedTaskPrintsTheAnswer() {
        model.reply("completed", text("Tudo em ordem."));
        assertEquals(AgentCommand.EXIT_DONE, run(KEY, "", false, "agent", project.toString(), "revê", "o", "projeto"));
        assertTrue(out.toString().contains("Tudo em ordem."));
        assertTrue(out.toString().contains("gemini-3.8-flash (Free Tier)"));
        assertTrue(out.toString().contains(".perseus/logs/agent-"));
        assertEquals("revê o projeto", model.requests().get(0).input().get(0).getAsJsonObject()
                .getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString());
    }

    @Test
    void systemPromptIsLoadedFromThePromptsFolder() throws IOException {
        model.reply("completed", text("ok"));
        run(KEY, "", false, "agent", project.toString(), "olá");
        String file = Files.readString(Path.of("prompts/gemini-system.md"), StandardCharsets.UTF_8);
        assertEquals(file, model.requests().get(0).systemInstruction());
    }

    @Test
    void missingKeyIsExplainedAndNoRequestIsMade() {
        assertEquals(AgentCommand.EXIT_USAGE, run(Map.of(), "", false, "agent", project.toString(), "x"));
        assertTrue(err.toString().contains("GEMINI_API_KEY"));
        assertTrue(created.isEmpty());
    }

    @Test
    void paidOrUnknownModelIsRefused() {
        Map<String, String> env = Map.of("GEMINI_API_KEY", "k", "GEMINI_MODEL", "gemini-4-carbon");
        assertEquals(AgentCommand.EXIT_USAGE, run(env, "", false, "agent", project.toString(), "x"));
        assertTrue(err.toString().contains("Free Tier"));
        assertTrue(created.isEmpty());
    }

    @Test
    void folderWithoutPomIsUsageError() {
        assertEquals(AgentCommand.EXIT_USAGE, run(KEY, "", false, "agent", temp.toString(), "x"));
        assertTrue(err.toString().contains("pom.xml"));
    }

    @Test
    void missingRequestIsUsageError() {
        assertEquals(AgentCommand.EXIT_USAGE, run(KEY, "", false, "agent", project.toString()));
        assertEquals(AgentCommand.EXIT_USAGE, run(KEY, "", false, "agent", project.toString(), "  "));
    }

    @Test
    void quotaExceededHasItsOwnExitCode() {
        model.fail(new QuotaExceededException("Quota gratuita da Gemini API atingida."));
        assertEquals(AgentCommand.EXIT_QUOTA, run(KEY, "", false, "agent", project.toString(), "x"));
        assertTrue(err.toString().contains("Quota gratuita"));
    }

    @Test
    void writesAreRefusedWithoutATerminal() {
        model.reply("requires_action", call("c1", "write_file", args("path", "A.txt", "content", "a\n")))
                .reply("completed", text("Não alterei."));
        assertEquals(AgentCommand.EXIT_DONE, run(KEY, "s\n", false, "agent", project.toString(), "cria A"));
        assertTrue(out.toString().contains("Sem terminal interativo"));
        assertFalse(Files.exists(project.resolve("A.txt")));
    }

    @Test
    void writesNeedAnExplicitYes() {
        model.reply("requires_action", call("c1", "write_file", args("path", "A.txt", "content", "a\n")))
                .reply("requires_action", call("c2", "write_file", args("path", "B.txt", "content", "b\n")))
                .reply("completed", text("Feito."));
        assertEquals(AgentCommand.EXIT_DONE, run(KEY, "s\n\n", true, "agent", project.toString(), "cria"));
        assertTrue(Files.exists(project.resolve("A.txt")), "respondeu 's'");
        assertFalse(Files.exists(project.resolve("B.txt")), "Enter sem resposta é 'não'");
        assertTrue(out.toString().contains("+ a"));
    }

    @Test
    void stepLimitIsAnAgentError() {
        for (int i = 0; i < 20; i++) {
            model.reply("requires_action", call("c" + i, "list_files", new JsonObject()));
        }
        assertEquals(AgentCommand.EXIT_ERROR, run(KEY, "", false, "agent", project.toString(), "x"));
        assertTrue(err.toString().contains("limite"));
    }
}

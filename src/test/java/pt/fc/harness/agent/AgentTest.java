package pt.fc.harness.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static pt.fc.harness.agent.FakeModel.args;
import static pt.fc.harness.agent.FakeModel.call;
import static pt.fc.harness.agent.FakeModel.text;
import static pt.fc.harness.agent.FakeModel.thought;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pt.fc.harness.exec.ScriptedProcessRunner;

class AgentTest {

    @TempDir
    Path project;

    private final FakeModel model = new FakeModel();
    private final List<String> progress = new ArrayList<>();
    private AgentLog log;

    @BeforeEach
    void setUp() throws IOException {
        Files.writeString(project.resolve("pom.xml"), "<project/>\n");
        log = AgentLog.open(project.toRealPath(),
                Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC));
    }

    @AfterEach
    void tearDown() throws IOException {
        log.close();
    }

    private Agent agent() throws IOException {
        AgentTools tools = new AgentTools(new PathGuard(project),
                new ScriptedProcessRunner((c, d) -> ScriptedProcessRunner.ok("")),
                () -> {
                    throw new IllegalStateException("sem Docker neste teste");
                }, question -> false, progress::add);
        return new Agent(model, tools, "INSTRUÇÕES", log, progress::add);
    }

    @Test
    void textOnlyAnswerEndsAfterOneRequest() throws Exception {
        model.reply("completed", text("Olá!"));
        assertEquals("Olá!", agent().run("diz olá"));

        assertEquals(1, model.requests().size());
        FakeModel.Request request = model.requests().get(0);
        assertEquals("INSTRUÇÕES", request.systemInstruction());
        assertEquals(7, request.tools().size());
        JsonObject first = request.input().get(0).getAsJsonObject();
        assertEquals("user_input", first.get("type").getAsString());
        assertTrue(first.toString().contains("diz olá"));
    }

    @Test
    void toolCallIsExecutedAndItsResultSentBack() throws Exception {
        model.reply("requires_action", thought("assinatura-123"), call("c1", "read_file", args("path", "pom.xml")))
                .reply("completed", text("O pom está vazio."));

        assertEquals("O pom está vazio.", agent().run("lê o pom"));

        JsonArray second = model.requests().get(1).input();
        assertEquals(4, second.size());
        // Os passos do modelo voltam exatamente como chegaram (incluindo a assinatura do "thought").
        assertEquals(thought("assinatura-123"), second.get(1).getAsJsonObject());
        assertEquals(call("c1", "read_file", args("path", "pom.xml")), second.get(2).getAsJsonObject());
        JsonObject result = second.get(3).getAsJsonObject();
        assertEquals("function_result", result.get("type").getAsString());
        assertEquals("c1", result.get("call_id").getAsString());
        assertEquals("read_file", result.get("name").getAsString());
        assertFalse(result.get("is_error").getAsBoolean());
        assertTrue(result.toString().contains("<project/>"));
        assertTrue(progress.stream().anyMatch(p -> p.contains("Gemini pediu read_file")));
    }

    @Test
    void severalCallsInOneResponseAreAllAnswered() throws Exception {
        model.reply("requires_action", call("a", "list_files", new JsonObject()),
                call("b", "read_file", args("path", "pom.xml")))
                .reply("completed", text("feito"));
        agent().run("explora");
        JsonArray second = model.requests().get(1).input();
        assertEquals("a", second.get(3).getAsJsonObject().get("call_id").getAsString());
        assertEquals("b", second.get(4).getAsJsonObject().get("call_id").getAsString());
    }

    @Test
    void invalidToolCallsAreReturnedAsErrorsSoTheModelCanRecover() throws Exception {
        model.reply("requires_action", call("c1", "apagar_tudo", new JsonObject()))
                .reply("completed", text("Desculpa, essa ferramenta não existe."));
        agent().run("apaga tudo");
        JsonObject result = model.requests().get(1).input().get(2).getAsJsonObject();
        assertTrue(result.get("is_error").getAsBoolean());
        assertTrue(progress.stream().anyMatch(p -> p.contains("Ferramenta desconhecida")));
    }

    @Test
    void refusedWriteIsReportedToTheModel() throws Exception {
        model.reply("requires_action", call("c1", "write_file", args("path", "A.java", "content", "x")))
                .reply("completed", text("Ok, não alterei."));
        agent().run("cria A.java");
        assertFalse(Files.exists(project.resolve("A.java")));
        assertTrue(model.requests().get(1).input().get(2).toString().contains("recusou"));
    }

    @Test
    void quotaErrorStopsImmediately() {
        model.reply("requires_action", call("c1", "list_files", new JsonObject()))
                .fail(new QuotaExceededException("quota"));
        assertThrows(QuotaExceededException.class, () -> agent().run("tarefa"));
        assertEquals(2, model.requests().size());
    }

    @Test
    void stepLimitProtectsTheQuota() throws Exception {
        for (int i = 0; i < Agent.MAX_STEPS; i++) {
            model.reply("requires_action", call("c" + i, "list_files", new JsonObject()));
        }
        AgentException e = assertThrows(AgentException.class, () -> agent().run("ciclo"));
        assertTrue(e.getMessage().contains("limite de " + Agent.MAX_STEPS));
        assertEquals(Agent.MAX_STEPS, model.requests().size());
    }

    @Test
    void incompleteAndEmptyAnswersAreExplained() throws Exception {
        model.reply("incomplete", text("Meio"));
        assertTrue(agent().run("x").contains("incompleta"));
        model.reply("completed");
        assertTrue(agent().run("y").contains("sem resposta"));
    }

    @Test
    void sessionIsLogged() throws Exception {
        model.reply("requires_action", call("c1", "read_file", args("path", "pom.xml")))
                .reply("completed", text("fim"));
        agent().run("lê o pom");
        String logText = Files.readString(log.file());
        assertTrue(logText.contains("PEDIDO"));
        assertTrue(logText.contains("lê o pom"));
        assertTrue(logText.contains("FERRAMENTA read_file"));
        assertTrue(logText.contains("RESPOSTA"));
        assertTrue(log.file().toString().contains(".perseus/logs/agent-20261202-100000"));
    }
}

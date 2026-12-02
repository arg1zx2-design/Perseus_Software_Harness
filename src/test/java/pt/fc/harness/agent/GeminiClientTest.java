package pt.fc.harness.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Testa o cliente HTTP com um transporte simulado: nenhum pedido sai para a rede. */
class GeminiClientTest {

    private static final String KEY = "AIza-chave-de-teste";
    private static final GeminiSettings SETTINGS = new GeminiSettings(KEY, "gemini-3.8-flash");

    private URI sentUri;
    private Map<String, String> sentHeaders;
    private String sentBody;

    private GeminiClient client(int status, String body) {
        return new GeminiClient(SETTINGS, (uri, headers, requestBody) -> {
            sentUri = uri;
            sentHeaders = headers;
            sentBody = requestBody;
            return new GeminiClient.Reply(status, body);
        });
    }

    private static JsonArray input() {
        JsonArray input = new JsonArray();
        input.add(FakeModel.text("olá"));
        return input;
    }

    @Test
    void requestUsesStatelessInteractionsApiWithKeyInHeader() throws Exception {
        JsonArray tools = new JsonArray();
        tools.add(JsonParser.parseString("{\"type\":\"function\",\"name\":\"read_file\"}"));
        client(200, "{\"status\":\"completed\",\"steps\":[]}").create("instruções", input(), tools);

        assertEquals("https://generativelanguage.googleapis.com/v1/interactions", sentUri.toString());
        assertEquals(KEY, sentHeaders.get("x-goog-api-key"));
        assertFalse(sentUri.toString().contains(KEY), "a chave nunca vai no URL");
        JsonObject body = JsonParser.parseString(sentBody).getAsJsonObject();
        assertEquals("gemini-3.8-flash", body.get("model").getAsString());
        assertFalse(body.get("store").getAsBoolean());
        assertEquals("instruções", body.get("system_instruction").getAsString());
        assertEquals(1, body.getAsJsonArray("input").size());
        assertEquals("read_file", body.getAsJsonArray("tools").get(0).getAsJsonObject().get("name").getAsString());
        assertFalse(sentBody.contains(KEY), "a chave nunca vai no corpo");
    }

    @Test
    void functionCallsAndTextAreReadFromSteps() throws Exception {
        ModelResponse response = client(200, """
                {"status":"requires_action","steps":[
                  {"type":"thought","signature":"abc"},
                  {"type":"model_output","content":[{"type":"text","text":"Vou ler."}]},
                  {"type":"function_call","id":"c1","name":"read_file","arguments":{"path":"pom.xml"}}
                ]}""").create("s", input(), new JsonArray());

        assertEquals("requires_action", response.status());
        assertEquals("Vou ler.", response.text());
        assertEquals(1, response.functionCalls().size());
        ModelResponse.FunctionCall call = response.functionCalls().get(0);
        assertEquals("c1", call.id());
        assertEquals("read_file", call.name());
        assertEquals("pom.xml", call.arguments().get("path").getAsString());
        assertEquals("abc", response.steps().get(0).getAsJsonObject().get("signature").getAsString());
    }

    @Test
    void quotaErrorStopsWithoutRetrying() {
        int[] calls = {0};
        GeminiClient client = new GeminiClient(SETTINGS, (uri, headers, body) -> {
            calls[0]++;
            return new GeminiClient.Reply(429, "{\"error\":{\"code\":429,\"message\":\"Quota exceeded\","
                    + "\"status\":\"RESOURCE_EXHAUSTED\"}}");
        });
        QuotaExceededException e = assertThrows(QuotaExceededException.class,
                () -> client.create("s", input(), new JsonArray()));
        assertEquals(1, calls[0], "um 429 nunca é repetido");
        assertTrue(e.getMessage().contains("não ativa faturação"));
        assertTrue(e.getMessage().contains("Quota exceeded"));
    }

    @Test
    void invalidKeyIsExplained() {
        AgentException e = assertThrows(AgentException.class,
                () -> client(403, "{\"error\":{\"message\":\"API key not valid " + KEY + "\"}}")
                        .create("s", input(), new JsonArray()));
        assertTrue(e.getMessage().contains("recusou a chave"));
        assertFalse(e.getMessage().contains(KEY), "a chave nunca aparece nas mensagens");
    }

    @Test
    void invalidKeyInTheRealErrorFormatIsExplained() {
        // Resposta real da API a uma chave inválida (2026-12-02): 400, com o erro dentro de uma lista.
        String body = """
                [{
                  "error": {
                    "code": 400,
                    "message": "API key not valid. Please pass a valid API key.",
                    "status": "INVALID_ARGUMENT",
                    "details": [{"@type": "type.googleapis.com/google.rpc.ErrorInfo", "reason": "API_KEY_INVALID",
                      "domain": "googleapis.com"}]
                  }
                }]
                """;
        AgentException e = assertThrows(AgentException.class,
                () -> client(400, body).create("s", input(), new JsonArray()));
        assertTrue(e.getMessage().contains("recusou a chave (API_KEY_INVALID)"));
        assertTrue(e.getMessage().contains("API key not valid"));
    }

    @Test
    void otherHttpErrorsAreReported() {
        assertTrue(error(400).getMessage().contains("(400)"));
        assertTrue(error(402).getMessage().contains("nunca ativa faturação"));
        assertTrue(error(404).getMessage().contains("gemini-3.8-flash"));
        assertTrue(error(503).getMessage().contains("Tenta mais tarde"));
        assertInstanceOf(QuotaExceededException.class, error(429));
    }

    private AgentException error(int status) {
        return assertThrows(AgentException.class, () -> client(status, "não é json").create("s", input(),
                new JsonArray()));
    }

    @Test
    void longApiMessagesAreShortened() {
        AgentException e = assertThrows(AgentException.class,
                () -> client(500, "{\"error\":{\"message\":\"" + "x".repeat(1000) + "\"}}")
                        .create("s", input(), new JsonArray()));
        assertTrue(e.getMessage().length() < 500);
    }

    @Test
    void invalidJsonResponseIsAnError() {
        AgentException e = assertThrows(AgentException.class,
                () -> client(200, "[1,2]").create("s", input(), new JsonArray()));
        assertTrue(e.getMessage().contains("Resposta inválida"));
        assertThrows(AgentException.class, () -> client(200, "{nada").create("s", input(), new JsonArray()));
    }

    @Test
    void failedInteractionIsAnError() {
        assertThrows(AgentException.class,
                () -> client(200, "{\"status\":\"failed\",\"steps\":[]}").create("s", input(), new JsonArray()));
    }

    @Test
    void missingStepsAreTreatedAsEmpty() throws Exception {
        ModelResponse response = client(200, "{\"status\":\"completed\"}").create("s", input(), new JsonArray());
        assertTrue(response.functionCalls().isEmpty());
        assertEquals("", response.text());
    }
}

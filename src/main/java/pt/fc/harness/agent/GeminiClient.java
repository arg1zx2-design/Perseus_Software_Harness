package pt.fc.harness.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Cliente da Gemini API (Interactions API, versão estável {@code v1}) feito com o {@code java.net.http}
 * do JDK.
 *
 * <ul>
 *   <li>A chave vai no cabeçalho {@code x-goog-api-key}, nunca no URL, para não aparecer em logs.</li>
 *   <li>{@code store: false}: a Google não guarda a conversa para pedidos seguintes; o Perseus reenvia
 *       o histórico completo em cada pedido (modo "stateless").</li>
 *   <li>As ferramentas são declaradas como funções; a API não executa nada, só devolve pedidos
 *       {@code function_call} que o Perseus valida e executa.</li>
 *   <li>Um 429 (quota gratuita esgotada) nunca é repetido: lança {@link QuotaExceededException}.</li>
 * </ul>
 */
public final class GeminiClient implements ModelClient {

    /** Endpoint da Interactions API (versão estável). */
    public static final URI ENDPOINT = URI.create("https://generativelanguage.googleapis.com/v1/interactions");

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(20);
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(180);
    private static final int MAX_API_MESSAGE_CHARS = 300;

    /**
     * Envia um pedido HTTP POST. Separado para os testes simularem a API sem rede.
     */
    @FunctionalInterface
    public interface Transport {

        /**
         * Envia o pedido.
         *
         * @param uri endereço
         * @param headers cabeçalhos
         * @param body corpo JSON
         * @return código HTTP e corpo da resposta
         * @throws IOException se houver um erro de rede
         */
        Reply post(URI uri, Map<String, String> headers, String body) throws IOException;
    }

    /**
     * Resposta HTTP.
     *
     * @param status código HTTP
     * @param body corpo da resposta
     */
    public record Reply(int status, String body) {
    }

    private final GeminiSettings settings;
    private final Transport transport;

    /**
     * Cria o cliente com o transporte HTTP real.
     *
     * @param settings chave e modelo
     */
    public GeminiClient(GeminiSettings settings) {
        this(settings, GeminiClient::httpPost);
    }

    /**
     * Cria o cliente com um transporte à escolha (usado nos testes).
     *
     * @param settings chave e modelo
     * @param transport envio dos pedidos
     */
    public GeminiClient(GeminiSettings settings, Transport transport) {
        this.settings = settings;
        this.transport = transport;
    }

    @Override
    public ModelResponse create(String systemInstruction, JsonArray input, JsonArray tools)
            throws AgentException, IOException {
        JsonObject request = new JsonObject();
        request.addProperty("model", settings.model());
        request.addProperty("store", false);
        request.addProperty("system_instruction", systemInstruction);
        request.add("input", input.deepCopy());
        request.add("tools", tools.deepCopy());

        Reply reply = transport.post(ENDPOINT, Map.of(
                "Content-Type", "application/json",
                "x-goog-api-key", settings.apiKey()), request.toString());
        if (reply.status() != 200) {
            throw errorFor(reply);
        }
        JsonObject body = parse(reply.body());
        String status = body.has("status") && body.get("status").isJsonPrimitive()
                ? body.get("status").getAsString() : "";
        if ("failed".equals(status) || "cancelled".equals(status)) {
            throw new AgentException("A Gemini API terminou o pedido com o estado '" + status + "'.");
        }
        JsonArray steps = body.has("steps") && body.get("steps").isJsonArray()
                ? body.getAsJsonArray("steps") : new JsonArray();
        return new ModelResponse(status, steps);
    }

    /** Traduz os erros HTTP da API em mensagens para o utilizador. */
    AgentException errorFor(Reply reply) {
        JsonObject error = errorObject(reply.body());
        String detail = apiMessage(error);
        if (reply.status() == 400 && error.toString().contains("API_KEY_INVALID")) {
            return new AgentException("A Gemini API recusou a chave (API_KEY_INVALID): confirma que a chave é"
                    + " válida e foi criada no Google AI Studio." + detail);
        }
        return switch (reply.status()) {
            case 429 -> new QuotaExceededException("Quota gratuita da Gemini API atingida (429 RESOURCE_EXHAUSTED)."
                    + " O Perseus parou os pedidos: não repete o pedido, não muda de modelo e não ativa"
                    + " faturação. Espera uns minutos (limite por minuto) ou até amanhã (limite diário)."
                    + detail);
            case 400 -> new AgentException("A Gemini API recusou o pedido (400)." + detail);
            case 401, 403 -> new AgentException("A Gemini API recusou a chave (" + reply.status() + "): confirma"
                    + " que a chave é válida e foi criada no Google AI Studio." + detail);
            case 402 -> new AgentException("A Gemini API pede pagamento (402). O Perseus só usa o Free Tier e"
                    + " nunca ativa faturação: confirma que o modelo e o projeto estão no Free Tier." + detail);
            case 404 -> new AgentException("Modelo '" + settings.model() + "' não encontrado (404)." + detail);
            default -> new AgentException("Erro da Gemini API (" + reply.status() + "). Tenta mais tarde." + detail);
        };
    }

    /**
     * O objeto {@code error} da resposta. A API devolve-o num objeto ({@code {"error": ...}}) ou numa
     * lista com um objeto ({@code [{"error": ...}]}, o formato real observado num 400).
     */
    private static JsonObject errorObject(String body) {
        try {
            JsonElement root = JsonParser.parseString(body);
            if (root.isJsonArray() && !root.getAsJsonArray().isEmpty()) {
                root = root.getAsJsonArray().get(0);
            }
            JsonElement error = root.isJsonObject() ? root.getAsJsonObject().get("error") : null;
            if (error != null && error.isJsonObject()) {
                return error.getAsJsonObject();
            }
        } catch (JsonParseException | IllegalStateException e) {
            // corpo que não é JSON: sem detalhes
        }
        return new JsonObject();
    }

    /** Mensagem de erro da API ({@code error.message}), curta e sem a chave. */
    private String apiMessage(JsonObject error) {
        JsonElement text = error.get("message");
        String message = text != null && text.isJsonPrimitive() ? text.getAsString() : "";
        if (message.isBlank()) {
            return "";
        }
        message = message.replace(settings.apiKey(), "***");
        if (message.length() > MAX_API_MESSAGE_CHARS) {
            message = message.substring(0, MAX_API_MESSAGE_CHARS) + "...";
        }
        return " Mensagem da API: " + message;
    }

    private static JsonObject parse(String body) throws AgentException {
        try {
            JsonElement root = JsonParser.parseString(body);
            if (root.isJsonObject()) {
                return root.getAsJsonObject();
            }
        } catch (JsonParseException e) {
            // tratado abaixo
        }
        throw new AgentException("Resposta inválida da Gemini API (não é um objeto JSON).");
    }

    /** Transporte real: HTTPS com tempos limite, sem redirecionamentos. */
    private static Reply httpPost(URI uri, Map<String, String> headers, String body) throws IOException {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri)
                .timeout(REQUEST_TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        headers.forEach(request::header);
        try (HttpClient client = HttpClient.newBuilder()
                .connectTimeout(CONNECT_TIMEOUT)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build()) {
            HttpResponse<String> response = client.send(request.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return new Reply(response.statusCode(), response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Pedido à Gemini API interrompido.", e);
        }
    }
}

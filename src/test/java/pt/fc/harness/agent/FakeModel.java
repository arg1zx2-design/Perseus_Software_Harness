package pt.fc.harness.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Modelo falso: devolve respostas pré-definidas por ordem e regista cada pedido recebido.
 * Permite testar o agente sem chave e sem rede (é o que a CI usa).
 */
public final class FakeModel implements ModelClient {

    /**
     * Um pedido recebido.
     *
     * @param systemInstruction instruções de sistema
     * @param input histórico enviado
     * @param tools ferramentas declaradas
     */
    public record Request(String systemInstruction, JsonArray input, JsonArray tools) {
    }

    private final Deque<Object> replies = new ArrayDeque<>();
    private final List<Request> requests = new ArrayList<>();

    /**
     * Acrescenta uma resposta com os passos dados.
     *
     * @param status estado da interação
     * @param steps passos do modelo
     * @return este modelo
     */
    public FakeModel reply(String status, JsonObject... steps) {
        JsonArray array = new JsonArray();
        for (JsonObject step : steps) {
            array.add(step);
        }
        replies.add(new ModelResponse(status, array));
        return this;
    }

    /**
     * Acrescenta um erro a lançar no próximo pedido.
     *
     * @param error o erro
     * @return este modelo
     */
    public FakeModel fail(AgentException error) {
        replies.add(error);
        return this;
    }

    /**
     * Pedidos recebidos.
     *
     * @return os pedidos, por ordem
     */
    public List<Request> requests() {
        return requests;
    }

    @Override
    public ModelResponse create(String systemInstruction, JsonArray input, JsonArray tools)
            throws AgentException, IOException {
        requests.add(new Request(systemInstruction, input.deepCopy(), tools.deepCopy()));
        Object next = replies.poll();
        if (next == null) {
            throw new IllegalStateException("O modelo falso não tem mais respostas.");
        }
        if (next instanceof AgentException error) {
            throw error;
        }
        return (ModelResponse) next;
    }

    /**
     * Passo {@code model_output} com texto.
     *
     * @param text o texto
     * @return o passo
     */
    public static JsonObject text(String text) {
        JsonObject content = new JsonObject();
        content.addProperty("type", "text");
        content.addProperty("text", text);
        JsonArray array = new JsonArray();
        array.add(content);
        JsonObject step = new JsonObject();
        step.addProperty("type", "model_output");
        step.add("content", array);
        return step;
    }

    /**
     * Passo {@code thought} com uma assinatura, que tem de ser reenviada sem alterações.
     *
     * @param signature a assinatura
     * @return o passo
     */
    public static JsonObject thought(String signature) {
        JsonObject step = new JsonObject();
        step.addProperty("type", "thought");
        step.addProperty("signature", signature);
        return step;
    }

    /**
     * Passo {@code function_call}.
     *
     * @param id identificador da chamada
     * @param name ferramenta
     * @param arguments argumentos
     * @return o passo
     */
    public static JsonObject call(String id, String name, JsonObject arguments) {
        JsonObject step = new JsonObject();
        step.addProperty("type", "function_call");
        step.addProperty("id", id);
        step.addProperty("name", name);
        step.add("arguments", arguments);
        return step;
    }

    /**
     * Argumentos a partir de pares chave/valor.
     *
     * @param pairs chave, valor, chave, valor...
     * @return o objeto JSON
     */
    public static JsonObject args(String... pairs) {
        JsonObject object = new JsonObject();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            object.addProperty(pairs[i], pairs[i + 1]);
        }
        return object;
    }
}

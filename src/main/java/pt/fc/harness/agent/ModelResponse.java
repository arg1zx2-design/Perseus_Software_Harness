package pt.fc.harness.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * Resposta do modelo no formato da Interactions API: um estado e uma lista de passos
 * ({@code thought}, {@code function_call}, {@code model_output}).
 *
 * <p>Os passos são guardados tal como chegaram, porque têm de ser reenviados sem alterações no
 * pedido seguinte (os passos {@code thought} levam uma assinatura que a API valida).
 *
 * @param status estado da interação (por exemplo {@code completed}, {@code requires_action})
 * @param steps passos gerados pelo modelo, sem alterações
 */
public record ModelResponse(String status, JsonArray steps) {

    /**
     * Copia os passos, para a resposta não ser alterada por fora.
     */
    public ModelResponse {
        steps = steps.deepCopy();
    }

    /**
     * Pedido do modelo para executar uma ferramenta.
     *
     * @param id identificador da chamada (reenviado no resultado como {@code call_id})
     * @param name nome da ferramenta
     * @param arguments argumentos, ainda por validar
     */
    public record FunctionCall(String id, String name, JsonObject arguments) {

        /**
         * Copia os argumentos, porque um {@link JsonObject} pode ser alterado.
         */
        public FunctionCall {
            arguments = arguments.deepCopy();
        }

        /**
         * Os argumentos, numa cópia.
         *
         * @return cópia dos argumentos
         */
        @Override
        public JsonObject arguments() {
            return arguments.deepCopy();
        }
    }

    /**
     * Os passos, numa cópia que pode ser alterada.
     *
     * @return cópia dos passos
     */
    @Override
    public JsonArray steps() {
        return steps.deepCopy();
    }

    /**
     * As chamadas de ferramentas pedidas pelo modelo, pela ordem em que aparecem.
     *
     * @return as chamadas (vazia se o modelo respondeu só com texto)
     */
    public List<FunctionCall> functionCalls() {
        List<FunctionCall> calls = new ArrayList<>();
        for (JsonElement element : steps) {
            JsonObject step = asObject(element);
            if (step != null && "function_call".equals(string(step, "type"))) {
                JsonObject arguments = step.has("arguments") && step.get("arguments").isJsonObject()
                        ? step.getAsJsonObject("arguments") : new JsonObject();
                calls.add(new FunctionCall(string(step, "id"), string(step, "name"), arguments));
            }
        }
        return calls;
    }

    /**
     * O texto final do modelo: junta o texto de todos os passos {@code model_output}.
     *
     * @return o texto (vazio se não houver)
     */
    public String text() {
        StringBuilder text = new StringBuilder();
        for (JsonElement element : steps) {
            JsonObject step = asObject(element);
            if (step == null || !"model_output".equals(string(step, "type"))
                    || !step.has("content") || !step.get("content").isJsonArray()) {
                continue;
            }
            for (JsonElement part : step.getAsJsonArray("content")) {
                JsonObject content = asObject(part);
                if (content != null && "text".equals(string(content, "type"))) {
                    String value = string(content, "text");
                    if (value != null) {
                        text.append(value);
                    }
                }
            }
        }
        return text.toString();
    }

    private static JsonObject asObject(JsonElement element) {
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static String string(JsonObject object, String field) {
        JsonElement value = object.get(field);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }
}

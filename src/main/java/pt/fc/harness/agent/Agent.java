package pt.fc.harness.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

/**
 * Ciclo do agente ("function calling" manual):
 * <ol>
 *   <li>envia ao Gemini o pedido do utilizador, as instruções de sistema e as ferramentas;</li>
 *   <li>se o Gemini pedir ferramentas ({@code function_call}), o Perseus valida e executa cada uma e
 *       devolve os resultados ({@code function_result});</li>
 *   <li>repete até o Gemini responder só com texto, ou até ao limite de passos.</li>
 * </ol>
 * Cada passo é um pedido à API; o limite de passos protege a quota gratuita.
 */
public final class Agent {

    /** Número máximo de pedidos ao Gemini numa execução. */
    public static final int MAX_STEPS = 15;

    private static final int MAX_ARGUMENT_PREVIEW = 120;

    private final ModelClient model;
    private final AgentTools tools;
    private final String systemPrompt;
    private final AgentLog log;
    private final Consumer<String> progress;

    /**
     * Cria o agente.
     *
     * @param model cliente do modelo (real ou falso nos testes)
     * @param tools ferramentas do projeto
     * @param systemPrompt instruções de sistema ({@code prompts/gemini-system.md})
     * @param log registo da sessão
     * @param progress recebe mensagens para mostrar ao utilizador
     */
    public Agent(ModelClient model, AgentTools tools, String systemPrompt, AgentLog log, Consumer<String> progress) {
        this.model = model;
        this.tools = tools;
        this.systemPrompt = systemPrompt;
        this.log = log;
        this.progress = progress;
    }

    /**
     * Executa um pedido do utilizador até o Gemini dar a resposta final.
     *
     * @param request pedido do utilizador
     * @return a resposta final do Gemini
     * @throws QuotaExceededException se a quota gratuita foi atingida (o agente pára de imediato)
     * @throws AgentException se a API falhar ou o limite de passos for atingido
     * @throws IOException se houver um erro de rede
     */
    public String run(String request) throws AgentException, IOException {
        log.write("PEDIDO", request);
        JsonArray history = new JsonArray();
        history.add(userInput(request));
        JsonArray declarations = AgentTools.declarations();

        for (int step = 1; step <= MAX_STEPS; step++) {
            ModelResponse response;
            try {
                response = model.create(systemPrompt, history, declarations);
            } catch (AgentException e) {
                log.write("ERRO", e.getMessage());
                throw e;
            }
            // Os passos do modelo voltam no pedido seguinte exatamente como chegaram.
            history.addAll(response.steps());
            List<ModelResponse.FunctionCall> calls = response.functionCalls();
            if (calls.isEmpty()) {
                String answer = response.text().strip();
                if ("incomplete".equals(response.status())) {
                    answer += "\n(A resposta do Gemini ficou incompleta: limite de tamanho atingido.)";
                }
                if (answer.isBlank()) {
                    answer = "(O Gemini terminou sem resposta em texto.)";
                }
                log.write("RESPOSTA", answer);
                return answer;
            }
            String thinking = response.text().strip();
            if (!thinking.isEmpty()) {
                progress.accept("Gemini: " + thinking);
            }
            for (ModelResponse.FunctionCall call : calls) {
                progress.accept("Gemini pediu " + call.name() + preview(call.arguments()));
                log.write("FERRAMENTA " + call.name(), call.arguments().toString());
                AgentTools.Result result = tools.execute(call.name(), call.arguments());
                log.write(result.error() ? "RESULTADO (erro)" : "RESULTADO", result.text());
                if (result.error()) {
                    progress.accept("  ↳ " + result.text().lines().findFirst().orElse(""));
                }
                history.add(functionResult(call, result));
            }
        }
        String message = "O agente atingiu o limite de " + MAX_STEPS + " pedidos ao Gemini sem terminar."
                + " Divide a tarefa em pedidos mais pequenos.";
        log.write("ERRO", message);
        throw new AgentException(message);
    }

    private static JsonObject userInput(String request) {
        JsonObject text = new JsonObject();
        text.addProperty("type", "text");
        text.addProperty("text", request);
        JsonArray content = new JsonArray();
        content.add(text);
        JsonObject step = new JsonObject();
        step.addProperty("type", "user_input");
        step.add("content", content);
        return step;
    }

    private static JsonObject functionResult(ModelResponse.FunctionCall call, AgentTools.Result result) {
        JsonObject text = new JsonObject();
        text.addProperty("type", "text");
        text.addProperty("text", result.text());
        JsonArray content = new JsonArray();
        content.add(text);
        JsonObject step = new JsonObject();
        step.addProperty("type", "function_result");
        step.addProperty("name", call.name());
        step.addProperty("call_id", call.id());
        step.add("result", content);
        step.addProperty("is_error", result.error());
        return step;
    }

    /** Argumentos resumidos para o utilizador (o conteúdo completo de um write_file aparece no diff). */
    private static String preview(JsonObject arguments) {
        JsonObject shown = arguments.deepCopy();
        if (shown.has("content")) {
            shown.addProperty("content", "...");
        }
        String text = shown.size() == 0 ? "" : " " + shown;
        return text.length() > MAX_ARGUMENT_PREVIEW ? text.substring(0, MAX_ARGUMENT_PREVIEW) + "...}" : text;
    }
}

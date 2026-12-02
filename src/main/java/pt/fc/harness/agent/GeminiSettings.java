package pt.fc.harness.agent;

import java.util.List;
import java.util.Map;

/**
 * Configuração da ligação ao Gemini, lida das variáveis de ambiente.
 *
 * <p>A chave vem de {@code GOOGLE_API_KEY} ou {@code GEMINI_API_KEY} (por esta ordem, como nos SDKs
 * da Google) e nunca é guardada em ficheiros nem mostrada. O modelo vem de {@code GEMINI_MODEL}
 * e tem de ser um dos modelos do Free Tier: o Perseus recusa outros modelos e nunca muda de modelo
 * sozinho.
 *
 * @param apiKey chave da Gemini API
 * @param model nome do modelo
 */
public record GeminiSettings(String apiKey, String model) {

    /** Variáveis onde se procura a chave, por ordem de prioridade. */
    public static final List<String> API_KEY_VARIABLES = List.of("GOOGLE_API_KEY", "GEMINI_API_KEY");

    /** Variável opcional para escolher o modelo. */
    public static final String MODEL_VARIABLE = "GEMINI_MODEL";

    /** Modelo usado quando {@code GEMINI_MODEL} não está definida. */
    public static final String DEFAULT_MODEL = "gemini-3.8-flash";

    /**
     * Modelos de texto disponíveis no Free Tier da Gemini API (verificados na página de preços em 2026-12-02).
     * Os outros modelos Gemini 4 (Carbon, Argon, Neon) não estão no Free Tier e são recusados.
     */
    public static final List<String> FREE_TIER_MODELS = List.of(
            "gemini-3.8-flash",
            "gemini-4-hydrogen",
            "gemini-3.6-flash",
            "gemini-3.5-flash-lite",
            "gemini-3.1-flash-lite",
            "gemini-2.5-flash-lite");

    /**
     * Lê a configuração das variáveis de ambiente.
     *
     * @param env variáveis de ambiente
     * @return a configuração
     * @throws AgentException se a chave não estiver definida ou o modelo não for do Free Tier
     */
    public static GeminiSettings fromEnvironment(Map<String, String> env) throws AgentException {
        String key = apiKey(env);
        if (key == null) {
            throw new AgentException("A chave da Gemini API não está configurada. Define a variável de ambiente"
                    + " GOOGLE_API_KEY ou GEMINI_API_KEY (ex.: export GEMINI_API_KEY=...)."
                    + " Os comandos 'new', 'check' e 'doctor' funcionam sem chave.");
        }
        return new GeminiSettings(key, model(env));
    }

    /**
     * Procura a chave nas variáveis de ambiente.
     *
     * @param env variáveis de ambiente
     * @return a chave, ou {@code null} se nenhuma variável estiver definida
     */
    public static String apiKey(Map<String, String> env) {
        return API_KEY_VARIABLES.stream()
                .map(env::get)
                .filter(value -> value != null && !value.isBlank())
                .map(String::strip)
                .findFirst()
                .orElse(null);
    }

    /**
     * Determina o modelo a usar.
     *
     * @param env variáveis de ambiente
     * @return o modelo de {@code GEMINI_MODEL} ou o modelo por omissão
     * @throws AgentException se o modelo não for um dos modelos do Free Tier
     */
    public static String model(Map<String, String> env) throws AgentException {
        String value = env.get(MODEL_VARIABLE);
        if (value == null || value.isBlank()) {
            return DEFAULT_MODEL;
        }
        String model = value.strip();
        if (!FREE_TIER_MODELS.contains(model)) {
            throw new AgentException("O modelo '" + model + "' (GEMINI_MODEL) não está na lista de modelos do"
                    + " Free Tier aceites pelo Perseus: " + String.join(", ", FREE_TIER_MODELS) + ".");
        }
        return model;
    }

    /**
     * Nunca inclui a chave: um {@code toString} de record normal mostrá-la-ia em logs ou erros.
     *
     * @return o modelo, com a chave ocultada
     */
    @Override
    public String toString() {
        return "GeminiSettings[apiKey=***, model=" + model + "]";
    }
}

package pt.fc.harness.agent;

import com.google.gson.JsonArray;
import java.io.IOException;

/**
 * Um pedido ao modelo. A implementação real é {@link GeminiClient}; os testes usam um modelo falso
 * com respostas pré-definidas, por isso nenhum teste (nem a CI) precisa de uma chave real.
 */
public interface ModelClient {

    /**
     * Envia o histórico completo da conversa e devolve os passos gerados pelo modelo.
     *
     * @param systemInstruction instruções de sistema (o conteúdo de {@code prompts/gemini-system.md})
     * @param input histórico: pedido do utilizador, passos do modelo e resultados das ferramentas
     * @param tools declarações das ferramentas que o modelo pode pedir
     * @return a resposta do modelo
     * @throws QuotaExceededException se a quota gratuita foi atingida
     * @throws AgentException se a API recusar o pedido
     * @throws IOException se houver um erro de rede
     */
    ModelResponse create(String systemInstruction, JsonArray input, JsonArray tools)
            throws AgentException, IOException;
}

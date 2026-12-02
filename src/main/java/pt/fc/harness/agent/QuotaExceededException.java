package pt.fc.harness.agent;

import java.io.Serial;

/**
 * A Gemini API respondeu 429 (RESOURCE_EXHAUSTED): a quota gratuita (por minuto ou por dia) foi atingida.
 * O agente pára de fazer pedidos imediatamente: não repete o pedido, não muda de modelo e nunca
 * ativa faturação.
 */
public final class QuotaExceededException extends AgentException {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Cria o erro.
     *
     * @param message mensagem para o utilizador
     */
    public QuotaExceededException(String message) {
        super(message);
    }
}

package pt.fc.harness.agent;

import java.io.Serial;

/**
 * Erro do agente que deve ser mostrado ao utilizador: chave em falta, modelo inválido,
 * erro da Gemini API, limite de passos atingido, etc. A mensagem é escrita para o utilizador.
 */
public class AgentException extends Exception {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * Cria o erro.
     *
     * @param message mensagem para o utilizador
     */
    public AgentException(String message) {
        super(message);
    }
}

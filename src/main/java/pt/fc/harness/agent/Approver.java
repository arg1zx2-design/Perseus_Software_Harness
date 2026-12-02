package pt.fc.harness.agent;

import java.io.IOException;

/**
 * Pede autorização explícita ao utilizador antes de uma operação que altera ficheiros.
 * Sem terminal interativo a resposta é sempre "não".
 */
@FunctionalInterface
public interface Approver {

    /**
     * Mostra a pergunta e devolve a decisão do utilizador.
     *
     * @param question descrição da operação, com as diferenças
     * @return {@code true} só se o utilizador autorizou
     * @throws IOException se não for possível ler a resposta
     */
    boolean approve(String question) throws IOException;
}

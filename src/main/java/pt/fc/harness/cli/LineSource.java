package pt.fc.harness.cli;

import java.io.IOException;

/**
 * Origem das linhas escritas pelo utilizador no terminal interativo.
 */
interface LineSource {

    /**
     * Mostra o prompt e lê uma linha.
     *
     * @param prompt texto mostrado antes da linha (por exemplo {@code perseus> })
     * @return a linha escrita, sem o fim de linha, ou {@code null} se a entrada terminou
     * @throws IOException se não for possível ler o terminal
     */
    String readLine(String prompt) throws IOException;
}

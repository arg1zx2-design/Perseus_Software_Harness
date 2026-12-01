package pt.fc.harness.exec;

/**
 * Resultado de um processo externo.
 *
 * @param exitCode código de saída (-1 se o processo foi terminado por exceder o tempo limite)
 * @param output saída normal e de erro juntas, possivelmente truncada
 * @param timedOut {@code true} se o processo excedeu o tempo limite e foi terminado
 */
public record ProcessResult(int exitCode, String output, boolean timedOut) {

    /**
     * Indica se o processo terminou a tempo e com código 0.
     *
     * @return {@code true} em caso de sucesso
     */
    public boolean succeeded() {
        return !timedOut && exitCode == 0;
    }
}

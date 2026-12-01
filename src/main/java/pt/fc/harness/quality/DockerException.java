package pt.fc.harness.quality;

/**
 * O Docker não está disponível ou falhou ao preparar a imagem. A mensagem é dirigida ao utilizador.
 */
public final class DockerException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Cria a exceção.
     *
     * @param message explicação para o utilizador
     */
    public DockerException(String message) {
        super(message);
    }

    /**
     * Cria a exceção com a causa original.
     *
     * @param message explicação para o utilizador
     * @param cause causa original
     */
    public DockerException(String message, Throwable cause) {
        super(message, cause);
    }
}

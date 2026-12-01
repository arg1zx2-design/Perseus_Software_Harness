package pt.fc.harness.exec;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Executor falso para testes: regista cada comando e responde com a função dada,
 * sem executar nada. Permite simular o Docker (disponível, indisponível, imagem em falta...).
 */
public final class ScriptedProcessRunner implements ProcessRunner {

    /** Resposta a um comando. */
    @FunctionalInterface
    public interface Script {
        /**
         * Responde a um comando.
         *
         * @param command o comando pedido
         * @param workDir pasta de trabalho
         * @return o resultado simulado
         * @throws IOException para simular um programa inexistente
         */
        ProcessResult respond(List<String> command, Path workDir) throws IOException;
    }

    private final Script script;
    private final List<List<String>> commands = new ArrayList<>();

    /**
     * Cria o executor.
     *
     * @param script função que responde a cada comando
     */
    public ScriptedProcessRunner(Script script) {
        this.script = script;
    }

    /**
     * Resultado de sucesso com a saída dada.
     *
     * @param output saída
     * @return o resultado
     */
    public static ProcessResult ok(String output) {
        return new ProcessResult(0, output, false);
    }

    /**
     * Resultado de falha com a saída dada.
     *
     * @param output saída
     * @return o resultado
     */
    public static ProcessResult failed(String output) {
        return new ProcessResult(1, output, false);
    }

    @Override
    public ProcessResult run(List<String> command, Path workDir, Duration timeout) throws IOException {
        commands.add(List.copyOf(command));
        return script.respond(command, workDir);
    }

    /**
     * Comandos executados, pela ordem.
     *
     * @return cópia da lista
     */
    public List<List<String>> commands() {
        return List.copyOf(commands);
    }

    /**
     * Primeiro comando que começa pelos argumentos dados.
     *
     * @param prefix por exemplo {@code "docker", "run"}
     * @return o comando
     * @throws AssertionError se nenhum comando corresponder
     */
    public List<String> find(String... prefix) {
        return commands.stream()
                .filter(c -> c.size() >= prefix.length && c.subList(0, prefix.length).equals(List.of(prefix)))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Comando não executado: " + List.of(prefix)));
    }
}

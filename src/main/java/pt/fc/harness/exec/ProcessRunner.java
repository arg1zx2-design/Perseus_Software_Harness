package pt.fc.harness.exec;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * Único ponto do Perseus que executa programas externos (git, docker).
 * O comando é sempre uma lista de argumentos: nunca passa por uma shell, por isso não há
 * interpretação de {@code ;}, {@code |}, {@code $()} ou outros metacaracteres.
 * É uma interface para os testes poderem usar uma implementação falsa.
 */
public interface ProcessRunner {

    /**
     * Executa um programa e espera que termine.
     *
     * @param command programa e argumentos, por exemplo {@code ["git", "init"]}
     * @param workDir diretório de trabalho do processo
     * @param timeout tempo máximo; depois disso o processo é terminado
     * @return o resultado do processo
     * @throws IOException se o programa não puder ser iniciado (por exemplo, não está instalado)
     */
    ProcessResult run(List<String> command, Path workDir, Duration timeout) throws IOException;
}

package pt.fc.harness.cli;

import java.nio.file.Path;
import java.util.Map;
import pt.fc.harness.exec.ProcessRunner;
import pt.fc.harness.project.PerseusHome;
import pt.fc.harness.quality.DockerMavenRunner;
import pt.fc.harness.quality.QualityChecker;

/**
 * Dependências partilhadas pelos comandos. O {@code main} cria as reais; os testes passam falsas
 * (executor de processos falso, variáveis de ambiente controladas, cache numa pasta temporária).
 *
 * @param home localização do Perseus (template e Dockerfile)
 * @param runner executor de processos externos (git, docker)
 * @param env variáveis de ambiente
 * @param mavenCache pasta do host usada como cache de dependências Maven do contentor
 */
record Context(PerseusHome home, ProcessRunner runner, Map<String, String> env, Path mavenCache) {

    /**
     * Copia as variáveis de ambiente para o contexto ser imutável.
     */
    Context {
        env = Map.copyOf(env);
    }

    /**
     * Cria o executor do Maven em Docker. Só é chamado quando um comando precisa dele,
     * para {@code help} e {@code new} funcionarem mesmo sem o Dockerfile.
     *
     * @return o executor
     * @throws IllegalStateException se o Dockerfile não for encontrado
     */
    DockerMavenRunner docker() {
        return new DockerMavenRunner(runner, home.dockerDir(), mavenCache);
    }

    /**
     * Cria o verificador de qualidade.
     *
     * @return o verificador
     * @throws IllegalStateException se o Dockerfile não for encontrado
     */
    QualityChecker qualityChecker() {
        return new QualityChecker(docker());
    }
}

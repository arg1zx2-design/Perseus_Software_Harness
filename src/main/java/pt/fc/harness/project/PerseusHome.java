package pt.fc.harness.project;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Localiza a pasta de instalação do Perseus (onde estão {@code template/} e, mais tarde, {@code prompts/}).
 * O launcher {@code ./perseus} define a variável {@code PERSEUS_HOME}; sem ela usa-se a pasta atual.
 */
public final class PerseusHome {

    private final Path home;

    private PerseusHome(Path home) {
        this.home = home;
    }

    /**
     * Determina a pasta do Perseus.
     *
     * @param perseusHomeEnv valor da variável {@code PERSEUS_HOME} (pode ser {@code null})
     * @param currentDir pasta atual, usada quando a variável não está definida
     * @return a localização do Perseus
     */
    public static PerseusHome detect(String perseusHomeEnv, Path currentDir) {
        if (perseusHomeEnv != null && !perseusHomeEnv.isBlank()) {
            return new PerseusHome(Path.of(perseusHomeEnv).toAbsolutePath().normalize());
        }
        return new PerseusHome(currentDir.toAbsolutePath().normalize());
    }

    /**
     * Pasta do template de projetos Java.
     *
     * @return o caminho de {@code template/}
     * @throws IllegalStateException se o template não existir nessa pasta
     */
    public Path templateDir() {
        Path template = home.resolve("template");
        if (!Files.isRegularFile(template.resolve("pom.xml"))) {
            throw new IllegalStateException("Template não encontrado em " + template
                    + ". Usa o launcher ./perseus ou define PERSEUS_HOME com a pasta do Perseus.");
        }
        return template;
    }

    /**
     * Pasta com o Dockerfile da imagem que executa o Maven.
     *
     * @return o caminho de {@code docker/}
     * @throws IllegalStateException se o Dockerfile não existir nessa pasta
     */
    public Path dockerDir() {
        Path docker = home.resolve("docker");
        if (!Files.isRegularFile(docker.resolve("Dockerfile"))) {
            throw new IllegalStateException("Dockerfile não encontrado em " + docker
                    + ". Usa o launcher ./perseus ou define PERSEUS_HOME com a pasta do Perseus.");
        }
        return docker;
    }
}

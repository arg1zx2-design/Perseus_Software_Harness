package pt.fc.harness.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PerseusHomeTest {

    @Test
    void usesEnvironmentVariableWhenDefined() {
        Path repo = Path.of("").toAbsolutePath();
        PerseusHome home = PerseusHome.detect(repo.toString(), Path.of("/outro/sitio"));
        assertEquals(repo.resolve("template"), home.templateDir());
    }

    @Test
    void fallsBackToCurrentDirectory() {
        PerseusHome home = PerseusHome.detect("  ", Path.of(""));
        assertEquals(Path.of("").toAbsolutePath().resolve("template"), home.templateDir());
    }

    @Test
    void findsDockerfileFolder() {
        PerseusHome home = PerseusHome.detect(null, Path.of(""));
        assertEquals(Path.of("").toAbsolutePath().resolve("docker"), home.dockerDir());
    }

    @Test
    void missingDockerfileGivesClearError(@TempDir Path empty) {
        PerseusHome home = PerseusHome.detect(empty.toString(), Path.of(""));
        IllegalStateException e = assertThrows(IllegalStateException.class, home::dockerDir);
        assertEquals(true, e.getMessage().contains("Dockerfile"));
    }

    @Test
    void missingTemplateGivesClearError(@TempDir Path empty) {
        PerseusHome home = PerseusHome.detect(empty.toString(), Path.of(""));
        IllegalStateException e = assertThrows(IllegalStateException.class, home::templateDir);
        assertEquals(true, e.getMessage().contains("PERSEUS_HOME"));
    }
}

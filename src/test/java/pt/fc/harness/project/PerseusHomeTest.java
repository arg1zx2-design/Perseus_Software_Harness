package pt.fc.harness.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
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

    @Test
    void loadsTheAgentSystemPrompt() {
        String prompt = PerseusHome.detect(null, Path.of("")).systemPrompt();
        assertTrue(prompt.contains("Perseus"));
        assertTrue(prompt.contains("write_file"));
    }

    @Test
    void missingOrEmptySystemPromptIsReported(@TempDir Path dir) throws IOException {
        PerseusHome home = PerseusHome.detect(dir.toString(), Path.of(""));
        assertTrue(assertThrows(IllegalStateException.class, home::systemPrompt).getMessage()
                .contains("gemini-system.md"));
        Files.createDirectories(dir.resolve("prompts"));
        Files.writeString(dir.resolve("prompts/gemini-system.md"), "  \n");
        assertTrue(assertThrows(IllegalStateException.class, home::systemPrompt).getMessage().contains("vazio"));
    }
}

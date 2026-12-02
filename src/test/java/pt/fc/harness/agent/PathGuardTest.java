package pt.fc.harness.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PathGuardTest {

    @TempDir
    Path temp;

    private Path project;
    private PathGuard guard;

    @BeforeEach
    void setUp() throws IOException {
        project = Files.createDirectories(temp.resolve("projeto"));
        Files.createDirectories(project.resolve("src/main"));
        Files.writeString(project.resolve("pom.xml"), "<project/>");
        guard = new PathGuard(project);
    }

    private String rejected(String path) {
        return assertThrows(IllegalArgumentException.class, () -> guard.resolve(path)).getMessage();
    }

    @Test
    void relativePathsInsideTheProjectAreAccepted() throws IOException {
        assertEquals(project.toRealPath().resolve("pom.xml"), guard.resolve("pom.xml"));
        assertEquals(project.toRealPath().resolve("src/main/Novo.java"), guard.resolve("src/main/Novo.java"));
        assertEquals(project.toRealPath(), guard.resolve("."));
        assertEquals(project.toRealPath().resolve("pom.xml"), guard.resolve("src/../pom.xml"));
    }

    @Test
    void pathTraversalIsRejected() {
        assertTrue(rejected("../fora.txt").contains("fora da pasta do projeto"));
        assertTrue(rejected("src/../../fora.txt").contains("fora da pasta do projeto"));
    }

    @Test
    void absolutePathsAreRejected() {
        assertTrue(rejected("/etc/passwd").contains("relativo"));
        assertTrue(rejected("~/.bashrc").contains("relativo"));
    }

    @Test
    void emptyAndInvalidPathsAreRejected() {
        rejected("");
        rejected("   ");
        rejected(null);
        rejected("a\0b");
    }

    @Test
    void symbolicLinkToAFileOutsideIsRejected() throws IOException {
        Path outside = Files.writeString(temp.resolve("segredo.txt"), "x");
        Files.createSymbolicLink(project.resolve("link.txt"), outside);
        assertTrue(rejected("link.txt").contains("Links simbólicos"));
    }

    @Test
    void symbolicLinkInTheMiddleOfThePathIsRejected() throws IOException {
        Path outside = Files.createDirectories(temp.resolve("fora"));
        Files.createSymbolicLink(project.resolve("pasta"), outside);
        assertTrue(rejected("pasta/novo.txt").contains("Links simbólicos"));
    }

    @Test
    void protectedFoldersAreRejected() {
        assertTrue(rejected(".git/hooks/pre-commit").contains("protegida"));
        assertTrue(rejected(".perseus/logs/x.log").contains("protegida"));
        assertTrue(rejected("target/classes/App.class").contains("protegida"));
    }

    @Test
    void secretFilesAreRejectedButTheExampleIsAllowed() {
        assertTrue(rejected(".env").contains("segredos"));
        assertTrue(rejected("config/.env.local").contains("segredos"));
        guard.resolve(".env.example");
    }

    @Test
    void existingFileMustBeARegularFile() {
        assertEquals(guard.resolve("pom.xml"), guard.resolveExistingFile("pom.xml"));
        assertThrows(IllegalArgumentException.class, () -> guard.resolveExistingFile("src"));
        assertThrows(IllegalArgumentException.class, () -> guard.resolveExistingFile("nao-existe.txt"));
    }

    @Test
    void relativeUsesForwardSlashes() {
        assertEquals("src/main", guard.relative(guard.resolve("src/main")));
        assertEquals(".", guard.relative(guard.root()));
    }

    @Test
    void projectFolderMustExist() {
        assertThrows(IOException.class, () -> new PathGuard(temp.resolve("nao-existe")));
    }
}

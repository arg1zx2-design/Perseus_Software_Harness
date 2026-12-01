package pt.fc.harness.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class ProjectGeneratorTest {

    private static final Path REAL_TEMPLATE = Path.of("template");

    @TempDir
    Path workspace;

    private final ProjectSpec spec = ProjectSpec.of("ProjetoTeste", "pt.exemplo");

    @Test
    void generatesProjectFromRealTemplate() throws IOException {
        Path project = new ProjectGenerator(REAL_TEMPLATE).generate(spec, workspace);

        assertEquals(workspace.resolve("ProjetoTeste").toAbsolutePath(), project);
        String pom = Files.readString(project.resolve("pom.xml"));
        assertTrue(pom.contains("<groupId>pt.exemplo</groupId>"));
        assertTrue(pom.contains("<artifactId>projeto-teste</artifactId>"));
        assertTrue(pom.contains("<name>ProjetoTeste</name>"));
        assertFalse(pom.contains("<groupId>com.example</groupId>"));

        Path app = project.resolve("src/main/java/pt/exemplo/projetoteste/App.java");
        Path test = project.resolve("src/test/java/pt/exemplo/projetoteste/AppTest.java");
        assertTrue(Files.readString(app).startsWith("package pt.exemplo.projetoteste;"));
        assertTrue(Files.readString(test).startsWith("package pt.exemplo.projetoteste;"));
        assertFalse(Files.exists(project.resolve("src/main/java/com")));

        assertTrue(Files.isRegularFile(project.resolve("config/checkstyle.xml")));
        assertTrue(Files.isRegularFile(project.resolve(".mvn/wrapper/maven-wrapper.properties")));
        assertTrue(Files.isRegularFile(project.resolve(".gitignore")));
        assertFalse(Files.exists(project.resolve("target")));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void keepsMavenWrapperExecutable() throws IOException {
        Path project = new ProjectGenerator(REAL_TEMPLATE).generate(spec, workspace);
        assertTrue(Files.isExecutable(project.resolve("mvnw")));
    }

    @Test
    void refusesExistingDestination() throws IOException {
        Files.createDirectories(workspace.resolve("ProjetoTeste"));
        assertThrows(FileAlreadyExistsException.class,
                () -> new ProjectGenerator(REAL_TEMPLATE).generate(spec, workspace));
    }

    @Test
    void skipsBuildOutputOfTemplate(@TempDir Path template) throws IOException {
        writeMinimalTemplate(template);
        Files.createDirectories(template.resolve("target/classes"));
        Files.writeString(template.resolve("target/classes/lixo.txt"), "x");

        Path project = new ProjectGenerator(template).generate(spec, workspace);
        assertFalse(Files.exists(project.resolve("target")));
    }

    @Test
    @DisabledOnOs(OS.WINDOWS)
    void refusesSymbolicLinksAndCleansUp(@TempDir Path template) throws IOException {
        writeMinimalTemplate(template);
        Files.createSymbolicLink(template.resolve("segredo"), Path.of("/etc/hostname"));

        assertThrows(IOException.class, () -> new ProjectGenerator(template).generate(spec, workspace));
        assertFalse(Files.exists(workspace.resolve("ProjetoTeste")));
    }

    @Test
    void unexpectedTemplatePomFailsAndCleansUp(@TempDir Path template) throws IOException {
        Files.writeString(template.resolve("pom.xml"), "<project></project>");

        assertThrows(IllegalStateException.class, () -> new ProjectGenerator(template).generate(spec, workspace));
        assertFalse(Files.exists(workspace.resolve("ProjetoTeste")));
    }

    @Test
    void replaceOnceRequiresExactlyOneOccurrence() {
        assertEquals("aXc", ProjectGenerator.replaceOnce("abc", "b", "X"));
        assertThrows(IllegalStateException.class, () -> ProjectGenerator.replaceOnce("abcb", "b", "X"));
        assertThrows(IllegalStateException.class, () -> ProjectGenerator.replaceOnce("ac", "b", "X"));
    }

    @Test
    void mapPathOnlyMovesTemplatePackage() {
        assertEquals(Path.of("src/test/java/pt/exemplo/projetoteste/sub/A.java"),
                ProjectGenerator.mapPath(Path.of("src/test/java/com/example/app/sub/A.java"), spec));
        Path config = Path.of("config/checkstyle.xml");
        assertEquals(config, ProjectGenerator.mapPath(config, spec));
    }

    private static void writeMinimalTemplate(Path template) throws IOException {
        Files.writeString(template.resolve("pom.xml"),
                "<project><groupId>com.example</groupId><artifactId>app</artifactId><name>app</name></project>");
    }
}

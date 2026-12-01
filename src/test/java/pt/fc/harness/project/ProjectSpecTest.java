package pt.fc.harness.project;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class ProjectSpecTest {

    @Test
    void derivesArtifactIdAndPackage() {
        ProjectSpec spec = ProjectSpec.of("ProjetoTeste", "pt.exemplo");
        assertEquals("ProjetoTeste", spec.name());
        assertEquals("pt.exemplo", spec.groupId());
        assertEquals("projeto-teste", spec.artifactId());
        assertEquals("pt.exemplo.projetoteste", spec.packageName());
        assertEquals("pt/exemplo/projetoteste", spec.packagePath());
    }

    @ParameterizedTest
    @CsvSource({
        "ProjetoTeste, projeto-teste, projetoteste",
        "meu_app, meu-app, meu_app",
        "meu-app, meu-app, meuapp",
        "App2Go, app2-go, app2go",
        "x_, x, x_",
        "Ab__C, ab-c, ab__c"
    })
    void namesAreConverted(String name, String artifactId, String segment) {
        assertEquals(artifactId, ProjectSpec.toArtifactId(name));
        assertEquals(segment, ProjectSpec.toPackageSegment(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "1abc", "-abc", "com espaço", "a/b", "../x", "nome.com.ponto",
        "abcdefghijabcdefghijabcdefghijabcdefghijabcdefghijX"})
    void rejectsInvalidNames(String name) {
        assertThrows(IllegalArgumentException.class, () -> ProjectSpec.of(name, "pt.exemplo"));
    }

    @Test
    void rejectsNullName() {
        assertThrows(IllegalArgumentException.class, () -> ProjectSpec.of(null, "pt.exemplo"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "Pt.Exemplo", "pt..exemplo", "pt.", "1pt.exemplo", "pt.class", "pt-exemplo"})
    void rejectsInvalidGroupIds(String groupId) {
        assertThrows(IllegalArgumentException.class, () -> ProjectSpec.of("Demo", groupId));
    }

    @Test
    void rejectsNameThatBecomesJavaKeyword() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> ProjectSpec.of("Class", "pt.exemplo"));
        assertEquals(true, e.getMessage().startsWith("Pacote inválido"));
    }

    @Test
    void rejectsInvalidArtifactIdInCanonicalConstructor() {
        assertThrows(IllegalArgumentException.class,
                () -> new ProjectSpec("Demo", "pt.exemplo", "Demo", "pt.exemplo.demo"));
    }
}

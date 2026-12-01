package pt.fc.harness.quality;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.quality.CheckReport.Section;
import pt.fc.harness.quality.CheckReport.Status;

class ReportParserTest {

    private static final ProcessResult MAVEN_OK = new ProcessResult(0, "[INFO] BUILD SUCCESS", false);

    @TempDir
    Path project;

    private final ReportParser parser = new ReportParser();

    private Section section(CheckReport report, String prefix) {
        return report.sections().stream().filter(s -> s.name().startsWith(prefix)).findFirst().orElseThrow();
    }

    @Test
    void allChecksPassing() throws IOException {
        Reports.allPassing(project);
        CheckReport report = parser.parse(project, MAVEN_OK);

        assertTrue(report.passed());
        assertEquals(4, report.sections().size());
        report.sections().forEach(s -> assertEquals(Status.PASS, s.status(), s.name()));
        assertEquals("linhas 90.0% (mín. 60%), ramos 100.0% (mín. 50%)", section(report, "Cobertura").summary());
        assertTrue(report.format().contains("Resultado: PASSOU"));
    }

    @Test
    void checkstyleCountsOnlyErrorsAndShowsRelativePaths() throws IOException {
        Reports.checkstyle(project, 2);
        Section checkstyle = parser.checkstyle(project.resolve("target/checkstyle-result.xml"));

        assertEquals(Status.FAIL, checkstyle.status());
        assertEquals("2 violações", checkstyle.summary());
        assertEquals("src/main/java/com/example/app/App.java:1 Unused import - java.util.List.",
                checkstyle.details().get(0));
    }

    @Test
    void failedTestsAreListed() throws IOException {
        Reports.surefire(project, 3, 1);
        Section tests = parser.tests(project.resolve("target/surefire-reports"));

        assertEquals(Status.FAIL, tests.status());
        assertEquals("3 executados, 1 falhados, 0 com erro, 0 ignorados", tests.summary());
        assertEquals(List.of("AppTest.teste0: expected: <adeus> but was: <hello>"), tests.details());
    }

    @Test
    void zeroTestsFails() throws IOException {
        Reports.surefire(project, 0, 0);
        assertEquals(Status.FAIL, parser.tests(project.resolve("target/surefire-reports")).status());
    }

    @Test
    void coverageBelowPomThresholdFails() throws IOException {
        Reports.pom(project, Reports.POM);
        Reports.jacoco(project, 6, 2, 6, 0);
        Section coverage = parser.coverage(project.resolve("target/site/jacoco/jacoco.csv"),
                project.resolve("pom.xml"));

        assertEquals(Status.FAIL, coverage.status());
        assertEquals("linhas 25.0% (mín. 60%), ramos 0.0% (mín. 50%)", coverage.summary());
        assertEquals(2, coverage.details().size());
    }

    @Test
    void coverageThresholdIsReadFromPom() throws IOException {
        Reports.pom(project, Reports.POM.replace("0.60", "0.20"));
        Reports.jacoco(project, 6, 2, 0, 0);
        Section coverage = parser.coverage(project.resolve("target/site/jacoco/jacoco.csv"),
                project.resolve("pom.xml"));

        assertEquals(Status.PASS, coverage.status());
        assertEquals("linhas 25.0% (mín. 20%), ramos sem código a medir", coverage.summary());
    }

    @Test
    void coverageWithoutThresholdIsReportedButPasses() throws IOException {
        Reports.pom(project, "<project/>");
        Reports.jacoco(project, 9, 1, 1, 1);
        Section coverage = parser.coverage(project.resolve("target/site/jacoco/jacoco.csv"),
                project.resolve("pom.xml"));

        assertEquals(Status.PASS, coverage.status());
        assertTrue(coverage.summary().contains("sem mínimo definido"));
    }

    @Test
    void malformedCoverageCsvIsNotRun() throws IOException {
        Reports.write(project, "site/jacoco/jacoco.csv", "GROUP,CLASS\napp,App\n");
        assertEquals(Status.NOT_RUN, parser.coverage(project.resolve("target/site/jacoco/jacoco.csv"),
                project.resolve("pom.xml")).status());
    }

    @Test
    void spotbugsBugsAreListedWithLocation() throws IOException {
        Reports.spotbugs(project, 1);
        Section spotbugs = parser.spotbugs(project.resolve("target/spotbugsXml.xml"));

        assertEquals(Status.FAIL, spotbugs.status());
        assertEquals("1 bugs", spotbugs.summary());
        assertEquals("RV_RETURN_VALUE_IGNORED: Return value of String.trim() ignored in"
                + " com.example.app.App.bug(String) (com/example/app/App.java:20)", spotbugs.details().get(0));
    }

    @Test
    void mavenErrorsAreHiddenWhenSectionsExplainTheFailure() throws IOException {
        Reports.allPassing(project);
        Reports.surefire(project, 2, 1);
        CheckReport report = parser.parse(project, new ProcessResult(1, "[ERROR] There are test failures.", false));

        assertFalse(report.passed());
        assertFalse(report.format().contains("Erros do Maven:"));
    }

    @Test
    void detailsAreLimited() throws IOException {
        Reports.checkstyle(project, 25);
        Section checkstyle = parser.checkstyle(project.resolve("target/checkstyle-result.xml"));
        assertEquals("25 violações", checkstyle.summary());
        assertEquals(ReportParser.MAX_DETAILS, checkstyle.details().size());
    }

    @Test
    void missingReportsAreNotRunAndBuildFailureFails() {
        ProcessResult compileError = new ProcessResult(1, """
                [INFO] Compiling 1 source file
                [ERROR] /workspace/src/main/java/App.java:[3,1] class, interface, enum, or record expected
                [ERROR] To see the full stack trace of the errors, re-run Maven with the -e switch.
                [ERROR] [Help 1] http://cwiki.apache.org/confluence/display/MAVEN/MojoFailureException
                """, false);
        CheckReport report = parser.parse(project, compileError);

        report.sections().forEach(s -> assertEquals(Status.NOT_RUN, s.status(), s.name()));
        assertFalse(report.passed());
        assertEquals(List.of("/workspace/src/main/java/App.java:[3,1] class, interface, enum, or record expected"),
                report.mavenErrors());
        assertTrue(report.format().contains("Erros do Maven:"));
    }

    @Test
    void missingToolWithSuccessfulBuildDoesNotFail() throws IOException {
        Reports.allPassing(project);
        Files.delete(project.resolve("target/spotbugsXml.xml"));
        CheckReport report = parser.parse(project, MAVEN_OK);

        assertEquals(Status.NOT_RUN, section(report, "Bugs").status());
        assertTrue(report.passed());
    }

    @Test
    void timeoutFails() throws IOException {
        Reports.allPassing(project);
        CheckReport report = parser.parse(project, new ProcessResult(-1, "", true));
        assertFalse(report.passed());
        assertTrue(report.format().contains("tempo limite"));
    }

    @Test
    void xmlWithDoctypeIsRejected() throws IOException {
        // Proteção XXE: um relatório com DOCTYPE/entidades externas nunca é processado.
        Path report = project.resolve("evil.xml");
        Files.writeString(report, """
                <?xml version="1.0"?>
                <!DOCTYPE checkstyle [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <checkstyle><file name="&xxe;"/></checkstyle>
                """);
        assertNull(ReportParser.readXml(report));
        assertEquals(Status.NOT_RUN, parser.checkstyle(report).status());
    }

    @Test
    void invalidXmlIsIgnored() throws IOException {
        Path report = project.resolve("partido.xml");
        Files.writeString(report, "<checkstyle><file");
        assertNull(ReportParser.readXml(report));
    }
}

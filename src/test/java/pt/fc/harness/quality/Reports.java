package pt.fc.harness.quality;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Escreve relatórios de exemplo em {@code target/}, com o formato real produzido pelas ferramentas
 * (copiado de uma execução verdadeira no contentor), para testar o parser sem Docker.
 */
final class Reports {

    static final String POM = """
            <project>
              <properties>
                <jacoco.min.line.coverage>0.60</jacoco.min.line.coverage>
                <jacoco.min.branch.coverage>0.50</jacoco.min.branch.coverage>
              </properties>
            </project>
            """;

    private Reports() {
    }

    static void pom(Path project, String content) throws IOException {
        Files.writeString(project.resolve("pom.xml"), content);
    }

    static void checkstyle(Path project, int violations) throws IOException {
        StringBuilder errors = new StringBuilder();
        for (int i = 1; i <= violations; i++) {
            errors.append("<error line=\"").append(i).append("\" column=\"8\" severity=\"error\"")
                    .append(" message=\"Unused import - java.util.List.\" source=\"UnusedImportsCheck\"/>\n");
        }
        write(project, "checkstyle-result.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <checkstyle version="10.20.1">
                <file name="/workspace/src/main/java/com/example/app/App.java">
                %s<error line="9" severity="warning" message="Aviso que não reprova." source="X"/>
                </file>
                </checkstyle>
                """.formatted(errors));
    }

    static void surefire(Path project, int tests, int failures) throws IOException {
        StringBuilder cases = new StringBuilder();
        for (int i = 0; i < tests; i++) {
            cases.append("<testcase name=\"teste").append(i).append("\" classname=\"com.example.app.AppTest\">");
            if (i < failures) {
                cases.append("<failure message=\"expected: &lt;adeus&gt; but was: &lt;hello&gt;\"")
                        .append(" type=\"org.opentest4j.AssertionFailedError\">stack</failure>");
            }
            cases.append("</testcase>\n");
        }
        write(project, "surefire-reports/TEST-com.example.app.AppTest.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <testsuite name="com.example.app.AppTest" tests="%d" failures="%d" errors="0" skipped="0">
                <properties><property name="java.version" value="21"/></properties>
                %s</testsuite>
                """.formatted(tests, failures, cases));
    }

    static void jacoco(Path project, int linesMissed, int linesCovered, int branchesMissed, int branchesCovered)
            throws IOException {
        write(project, "site/jacoco/jacoco.csv",
                "GROUP,PACKAGE,CLASS,INSTRUCTION_MISSED,INSTRUCTION_COVERED,BRANCH_MISSED,BRANCH_COVERED,"
                        + "LINE_MISSED,LINE_COVERED,COMPLEXITY_MISSED,COMPLEXITY_COVERED,METHOD_MISSED,METHOD_COVERED\n"
                        + "app,com.example.app,App,20,5," + branchesMissed + "," + branchesCovered + ","
                        + linesMissed + "," + linesCovered + ",5,2,2,2\n");
    }

    static void spotbugs(Path project, int bugs) throws IOException {
        StringBuilder instances = new StringBuilder();
        for (int i = 0; i < bugs; i++) {
            instances.append("""
                    <BugInstance type="RV_RETURN_VALUE_IGNORED" priority="1" category="CORRECTNESS">
                    <ShortMessage>Method ignores return value</ShortMessage>
                    <LongMessage>Return value of String.trim() ignored in com.example.app.App.bug(String)</LongMessage>
                    <Class classname="com.example.app.App"><SourceLine classname="com.example.app.App"
                      sourcepath="com/example/app/App.java" start="1" end="30"/></Class>
                    <SourceLine classname="com.example.app.App" start="20" end="20"
                      sourcepath="com/example/app/App.java" primary="true"/>
                    </BugInstance>
                    """);
        }
        write(project, "spotbugsXml.xml", """
                <?xml version="1.0" encoding="UTF-8"?>
                <BugCollection version="4.8.6" sequence="0">
                %s</BugCollection>
                """.formatted(instances));
    }

    /** Projeto completo em que todas as verificações passam. */
    static void allPassing(Path project) throws IOException {
        pom(project, POM);
        checkstyle(project, 0);
        surefire(project, 2, 0);
        jacoco(project, 1, 9, 0, 2);
        spotbugs(project, 0);
    }

    static void write(Path project, String relative, String content) throws IOException {
        Path file = project.resolve("target").resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}

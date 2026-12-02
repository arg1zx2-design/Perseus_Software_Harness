package pt.fc.harness.quality;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import pt.fc.harness.exec.ProcessResult;
import pt.fc.harness.quality.CheckReport.Section;
import pt.fc.harness.quality.CheckReport.Status;

/**
 * Lê os relatórios que o Maven deixa em {@code target/} e transforma-os num {@link CheckReport}.
 * Cada ferramenta é lida de forma independente: cobertura (JaCoCo) e análise estática
 * (Checkstyle, SpotBugs) são secções distintas.
 */
public final class ReportParser {

    static final int MAX_DETAILS = 10;
    static final int MAX_MAVEN_ERRORS = 15;
    private static final int MAX_MESSAGE_CHARS = 200;
    private static final String CONTAINER_PREFIX = DockerMavenRunner.CONTAINER_PROJECT + "/";

    /**
     * Constrói o relatório de um projeto depois de o Maven ter corrido.
     *
     * @param projectDir pasta do projeto
     * @param maven resultado do Maven
     * @return o relatório
     */
    public CheckReport parse(Path projectDir, ProcessResult maven) {
        Path target = projectDir.resolve("target");
        List<Section> sections = List.of(
                checkstyle(target.resolve("checkstyle-result.xml")),
                tests(target.resolve("surefire-reports")),
                coverage(target.resolve("site/jacoco/jacoco.csv"), projectDir.resolve("pom.xml")),
                spotbugs(target.resolve("spotbugsXml.xml")));
        return new CheckReport(sections, maven.exitCode(), maven.timedOut(), mavenErrors(maven.output()));
    }

    /**
     * Constrói um relatório só com a secção de testes (ferramenta {@code run_tests} do agente).
     *
     * @param projectDir pasta do projeto
     * @param maven resultado do Maven
     * @return o relatório
     */
    public CheckReport parseTests(Path projectDir, ProcessResult maven) {
        Section tests = tests(projectDir.resolve("target").resolve("surefire-reports"));
        return new CheckReport(List.of(tests), maven.exitCode(), maven.timedOut(), mavenErrors(maven.output()));
    }

    /** Checkstyle: cada {@code <error>} de severidade "error" é uma violação que reprova o projeto. */
    Section checkstyle(Path report) {
        String name = "Estilo (Checkstyle)";
        Document doc = readXml(report);
        if (doc == null) {
            return notRun(name);
        }
        List<String> details = new ArrayList<>();
        int violations = 0;
        for (Element file : elements(doc.getDocumentElement(), "file")) {
            for (Element error : elements(file, "error")) {
                if ("error".equals(error.getAttribute("severity"))) {
                    violations++;
                    addDetail(details, relative(file.getAttribute("name")) + ":" + error.getAttribute("line")
                            + " " + error.getAttribute("message"));
                }
            }
        }
        Status status = violations == 0 ? Status.PASS : Status.FAIL;
        return new Section(name, status, violations + " violações", details);
    }

    /** Surefire: soma os ficheiros TEST-*.xml; zero testes também reprova (não há verificação real). */
    Section tests(Path reportsDir) {
        String name = "Testes (JUnit)";
        List<Path> files = listFiles(reportsDir, "TEST-", ".xml");
        if (files.isEmpty()) {
            return notRun(name);
        }
        int total = 0;
        int failures = 0;
        int errors = 0;
        int skipped = 0;
        List<String> details = new ArrayList<>();
        for (Path file : files) {
            Document doc = readXml(file);
            if (doc == null) {
                continue;
            }
            Element suite = doc.getDocumentElement();
            total += intAttribute(suite, "tests");
            failures += intAttribute(suite, "failures");
            errors += intAttribute(suite, "errors");
            skipped += intAttribute(suite, "skipped");
            for (Element testCase : elements(suite, "testcase")) {
                for (Element problem : childElements(testCase)) {
                    if ("failure".equals(problem.getTagName()) || "error".equals(problem.getTagName())) {
                        addDetail(details, simpleName(testCase.getAttribute("classname")) + "."
                                + testCase.getAttribute("name") + ": " + problem.getAttribute("message"));
                    }
                }
            }
        }
        Status status = total > 0 && failures == 0 && errors == 0 ? Status.PASS : Status.FAIL;
        String summary = String.format("%d executados, %d falhados, %d com erro, %d ignorados",
                total, failures, errors, skipped);
        return new Section(name, status, summary, details);
    }

    /** JaCoCo: soma linhas e ramos do CSV e compara com os limiares definidos no pom.xml do projeto. */
    Section coverage(Path csv, Path pom) {
        String name = "Cobertura (JaCoCo)";
        if (!Files.isRegularFile(csv)) {
            return notRun(name);
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(csv, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return notRun(name);
        }
        if (lines.isEmpty()) {
            return notRun(name);
        }
        List<String> header = Arrays.asList(lines.get(0).split(","));
        int lineMissedCol = header.indexOf("LINE_MISSED");
        int lineCoveredCol = header.indexOf("LINE_COVERED");
        int branchMissedCol = header.indexOf("BRANCH_MISSED");
        int branchCoveredCol = header.indexOf("BRANCH_COVERED");
        long lineMissed = 0;
        long lineCovered = 0;
        long branchMissed = 0;
        long branchCovered = 0;
        try {
            for (String row : lines.subList(1, lines.size())) {
                String[] cells = row.split(",");
                lineMissed += Long.parseLong(cells[lineMissedCol]);
                lineCovered += Long.parseLong(cells[lineCoveredCol]);
                branchMissed += Long.parseLong(cells[branchMissedCol]);
                branchCovered += Long.parseLong(cells[branchCoveredCol]);
            }
        } catch (NumberFormatException | IndexOutOfBoundsException e) {
            // Relatório malformado (ou coluna inexistente, índice -1): tratado como ausente.
            return notRun(name);
        }
        OptionalDouble lineMin = pomProperty(pom, "jacoco.min.line.coverage");
        OptionalDouble branchMin = pomProperty(pom, "jacoco.min.branch.coverage");
        List<String> details = new ArrayList<>();
        boolean linesOk = meets("linhas", lineCovered, lineMissed, lineMin, details);
        boolean branchesOk = meets("ramos", branchCovered, branchMissed, branchMin, details);
        String summary = "linhas " + describe(lineCovered, lineMissed, lineMin)
                + ", ramos " + describe(branchCovered, branchMissed, branchMin);
        return new Section(name, linesOk && branchesOk ? Status.PASS : Status.FAIL, summary, details);
    }

    /** SpotBugs: cada {@code <BugInstance>} é um erro provável que reprova o projeto. */
    Section spotbugs(Path report) {
        String name = "Bugs (SpotBugs)";
        Document doc = readXml(report);
        if (doc == null) {
            return notRun(name);
        }
        List<Element> bugs = elements(doc.getDocumentElement(), "BugInstance");
        List<String> details = new ArrayList<>();
        for (Element bug : bugs) {
            String location = primarySourceLine(bug)
                    .map(line -> " (" + line.getAttribute("sourcepath") + ":" + line.getAttribute("start") + ")")
                    .orElse("");
            addDetail(details, bug.getAttribute("type") + ": " + childText(bug, "LongMessage") + location);
        }
        return new Section(name, bugs.isEmpty() ? Status.PASS : Status.FAIL, bugs.size() + " bugs", details);
    }

    /**
     * Linha do bug. Cada BugInstance tem vários SourceLine (o da classe, o do método...); o que
     * indica a linha exata é o filho direto marcado com {@code primary="true"}.
     */
    private static Optional<Element> primarySourceLine(Element bug) {
        List<Element> direct = childElements(bug).stream()
                .filter(e -> "SourceLine".equals(e.getTagName()))
                .toList();
        return direct.stream().filter(e -> "true".equals(e.getAttribute("primary"))).findFirst()
                .or(() -> direct.stream().findFirst());
    }

    /** Linhas [ERROR] do Maven, sem as linhas genéricas de ajuda. */
    static List<String> mavenErrors(String output) {
        return output.lines()
                .filter(line -> line.startsWith("[ERROR]"))
                .map(line -> line.substring("[ERROR]".length()).strip())
                .filter(line -> !line.isEmpty() && !line.startsWith("To see the full stack trace")
                        && !line.startsWith("Re-run Maven") && !line.startsWith("For more information")
                        && !line.startsWith("[Help"))
                .limit(MAX_MAVEN_ERRORS)
                .toList();
    }

    private static boolean meets(String label, long covered, long missed, OptionalDouble minimum,
            List<String> details) {
        long total = covered + missed;
        if (minimum.isEmpty() || total == 0) {
            return true;
        }
        double ratio = (double) covered / total;
        if (ratio + 1e-9 < minimum.getAsDouble()) {
            details.add(String.format(Locale.ROOT, "cobertura de %s %.1f%% abaixo do mínimo de %.0f%%",
                    label, ratio * 100, minimum.getAsDouble() * 100));
            return false;
        }
        return true;
    }

    private static String describe(long covered, long missed, OptionalDouble minimum) {
        long total = covered + missed;
        if (total == 0) {
            return "sem código a medir";
        }
        String percent = String.format(Locale.ROOT, "%.1f%%", 100.0 * covered / total);
        return minimum.isPresent()
                ? percent + String.format(Locale.ROOT, " (mín. %.0f%%)", minimum.getAsDouble() * 100)
                : percent + " (sem mínimo definido)";
    }

    /** Lê uma propriedade numérica de {@code <properties>} do pom.xml do projeto. */
    private static OptionalDouble pomProperty(Path pom, String property) {
        Document doc = readXml(pom);
        if (doc == null) {
            return OptionalDouble.empty();
        }
        for (Element properties : elements(doc.getDocumentElement(), "properties")) {
            for (Element value : elements(properties, property)) {
                try {
                    return OptionalDouble.of(Double.parseDouble(value.getTextContent().strip()));
                } catch (NumberFormatException e) {
                    return OptionalDouble.empty();
                }
            }
        }
        return OptionalDouble.empty();
    }

    /**
     * Lê um XML com as proteções recomendadas pela OWASP contra XXE: sem DOCTYPE, sem entidades
     * externas e sem XInclude. Os relatórios vêm de código do projeto, que não é de confiança.
     *
     * @return o documento, ou {@code null} se o ficheiro não existir ou for inválido
     */
    static Document readXml(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            // DefaultHandler não imprime nada; os erros chegam como SAXException.
            builder.setErrorHandler(new DefaultHandler());
            return builder.parse(file.toFile());
        } catch (ParserConfigurationException | SAXException | IOException e) {
            return null;
        }
    }

    private static List<Element> elements(Element parent, String tag) {
        NodeList nodes = parent.getElementsByTagName(tag);
        List<Element> result = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            result.add((Element) nodes.item(i));
        }
        return result;
    }

    private static List<Element> childElements(Element parent) {
        List<Element> result = new ArrayList<>();
        for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node instanceof Element element) {
                result.add(element);
            }
        }
        return result;
    }

    private static String childText(Element parent, String tag) {
        return elements(parent, tag).stream().findFirst().map(e -> e.getTextContent().strip()).orElse("");
    }

    private static int intAttribute(Element element, String attribute) {
        try {
            return Integer.parseInt(element.getAttribute(attribute));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static List<Path> listFiles(Path dir, String prefix, String suffix) {
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> {
                String fileName = String.valueOf(p.getFileName());
                return fileName.startsWith(prefix) && fileName.endsWith(suffix);
            }).sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static void addDetail(List<String> details, String detail) {
        if (details.size() < MAX_DETAILS) {
            details.add(detail.length() > MAX_MESSAGE_CHARS ? detail.substring(0, MAX_MESSAGE_CHARS) + "…" : detail);
        }
    }

    /** Caminhos do contentor ({@code /workspace/src/...}) passam a relativos ao projeto ({@code src/...}). */
    private static String relative(String path) {
        return path.startsWith(CONTAINER_PREFIX) ? path.substring(CONTAINER_PREFIX.length()) : path;
    }

    private static String simpleName(String className) {
        return className.substring(className.lastIndexOf('.') + 1);
    }

    private static Section notRun(String name) {
        return new Section(name, Status.NOT_RUN, "sem relatório (o build parou antes ou a ferramenta não está"
                + " configurada)", List.of());
    }
}

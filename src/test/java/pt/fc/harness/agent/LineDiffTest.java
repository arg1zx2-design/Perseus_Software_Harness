package pt.fc.harness.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

class LineDiffTest {

    @Test
    void newFileShowsOnlyAddedLines() {
        assertEquals(List.of("+ a", "+ b"), LineDiff.diff(List.of(), List.of("a", "b"), 10));
    }

    @Test
    void changedLineShowsRemovalAndAdditionAndSummarisesTheRest() {
        List<String> diff = LineDiff.diff(List.of("um", "dois", "três"), List.of("um", "DOIS", "três"), 10);
        assertEquals(List.of("  (1 linhas sem alterações)", "- dois", "+ DOIS", "  (1 linhas sem alterações)"), diff);
    }

    @Test
    void unchangedLinesBeforeTheFirstChangeAreCounted() {
        List<String> diff = LineDiff.diff(List.of("package x;", "", "class A {", "}"),
                List.of("package x;", "", "class A {", "    int soma;", "}"), 10);
        assertEquals(List.of("  (3 linhas sem alterações)", "+     int soma;", "  (1 linhas sem alterações)"), diff);
    }

    @Test
    void identicalFilesSayNothingChanged() {
        assertEquals(List.of("(sem alterações)"), LineDiff.diff(List.of("a"), List.of("a"), 10));
    }

    @Test
    void longDiffsAreCut() {
        List<String> diff = LineDiff.diff(List.of(), Collections.nCopies(30, "x"), 5);
        assertEquals(6, diff.size());
        assertTrue(diff.get(5).contains("mais 25 linhas"));
    }

    @Test
    void hugeFilesAreNotCompared() {
        List<String> big = Collections.nCopies(3000, "x");
        assertTrue(LineDiff.diff(big, big, 10).get(0).contains("diff não calculado"));
    }
}

package pt.fc.harness.cli;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ArgSplitterTest {

    @Test
    void splitsOnWhitespace() {
        assertArrayEquals(new String[] {"new", "--name", "x"}, ArgSplitter.split("  new   --name x "));
    }

    @Test
    void keepsQuotedTextTogether() {
        String[] expected = {"new", "--name", "Meu Projeto"};
        assertArrayEquals(expected, ArgSplitter.split("new --name \"Meu Projeto\""));
    }

    @Test
    void emptyLineHasNoArguments() {
        assertEquals(0, ArgSplitter.split("   ").length);
    }

    @Test
    void emptyQuotesGiveEmptyArgument() {
        assertArrayEquals(new String[] {""}, ArgSplitter.split("\"\""));
    }
}

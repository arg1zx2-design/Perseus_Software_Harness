package pt.fc.harness.agent;

import java.util.ArrayList;
import java.util.List;

/**
 * Diferenças linha a linha entre a versão atual e a nova versão de um ficheiro, mostradas ao
 * utilizador antes de autorizar uma escrita do agente. Linhas removidas começam por {@code "- "},
 * linhas novas por {@code "+ "}; zonas sem alterações são resumidas.
 */
final class LineDiff {

    /** Acima disto (linhas × linhas) não se calcula o diff, para não gastar memória. */
    private static final long MAX_CELLS = 4_000_000L;

    private LineDiff() {
    }

    /**
     * Calcula as diferenças.
     *
     * @param before linhas atuais (vazia para um ficheiro novo)
     * @param after linhas novas
     * @param maxLines número máximo de linhas devolvidas
     * @return as linhas do diff, com um aviso no fim se foram cortadas
     */
    static List<String> diff(List<String> before, List<String> after, int maxLines) {
        List<String> lines = new ArrayList<>();
        if ((long) before.size() * after.size() > MAX_CELLS) {
            lines.add("(ficheiro grande: " + before.size() + " → " + after.size() + " linhas; diff não calculado)");
            return lines;
        }
        // Maior subsequência comum (LCS), calculada do fim para o início.
        int[][] lcs = new int[before.size() + 1][after.size() + 1];
        for (int i = before.size() - 1; i >= 0; i--) {
            for (int j = after.size() - 1; j >= 0; j--) {
                lcs[i][j] = before.get(i).equals(after.get(j))
                        ? lcs[i + 1][j + 1] + 1 : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
            }
        }
        int i = 0;
        int j = 0;
        int unchanged = 0;
        while (i < before.size() || j < after.size()) {
            if (i < before.size() && j < after.size() && before.get(i).equals(after.get(j))) {
                unchanged++;
                i++;
                j++;
                continue;
            }
            // Mostra também as linhas iguais antes da primeira alteração, para se ver onde ela fica.
            if (unchanged > 0) {
                lines.add("  (" + unchanged + " linhas sem alterações)");
                unchanged = 0;
            }
            // Em caso de empate mostra primeiro a linha removida, como o diff habitual.
            if (i < before.size() && (j == after.size() || lcs[i + 1][j] >= lcs[i][j + 1])) {
                lines.add("- " + before.get(i++));
            } else {
                lines.add("+ " + after.get(j++));
            }
        }
        if (lines.isEmpty()) {
            lines.add("(sem alterações)");
        } else if (unchanged > 0) {
            lines.add("  (" + unchanged + " linhas sem alterações)");
        }
        if (lines.size() > maxLines) {
            int hidden = lines.size() - maxLines;
            lines = new ArrayList<>(lines.subList(0, maxLines));
            lines.add("... (mais " + hidden + " linhas de diferenças)");
        }
        return lines;
    }
}

package pt.fc.harness.cli;

import java.util.ArrayList;
import java.util.List;

/**
 * Divide uma linha escrita no terminal do Perseus em argumentos, respeitando aspas duplas.
 */
final class ArgSplitter {

    private ArgSplitter() {
    }

    /**
     * Separa a linha por espaços; o texto entre aspas duplas conta como um único argumento.
     *
     * @param line linha escrita pelo utilizador
     * @return os argumentos, sem as aspas
     */
    static String[] split(String line) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        boolean hasToken = false;
        for (char c : line.toCharArray()) {
            if (c == '"') {
                inQuotes = !inQuotes;
                hasToken = true;
            } else if (Character.isWhitespace(c) && !inQuotes) {
                if (hasToken) {
                    args.add(current.toString());
                    current.setLength(0);
                    hasToken = false;
                }
            } else {
                current.append(c);
                hasToken = true;
            }
        }
        if (hasToken) {
            args.add(current.toString());
        }
        return args.toArray(new String[0]);
    }
}

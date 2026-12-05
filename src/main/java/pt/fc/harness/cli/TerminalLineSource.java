package pt.fc.harness.cli;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.jline.keymap.KeyMap;
import org.jline.reader.Binding;
import org.jline.reader.EndOfFileException;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.Reference;
import org.jline.reader.UserInterruptException;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

/**
 * Lê linhas de um terminal real através da biblioteca JLine: as setas para cima e para baixo
 * percorrem os comandos já escritos nesta sessão, e as setas laterais movem o cursor na linha.
 *
 * <p>O histórico fica só em memória (não é gravado em disco): os pedidos ao agente podem conter
 * informação do projeto. A expansão de eventos ({@code !}) está desligada, para um pedido como
 * {@code "corrige isto!"} chegar ao comando tal como foi escrito.
 */
final class TerminalLineSource implements LineSource {

    private final LineReader reader;

    /**
     * Setas no formato "normal" ({@code ESC [ A}). A JLine já reconhece o formato que o terminal
     * declara (normalmente {@code ESC O A}); alguns terminais enviam este, por isso ligamos os dois.
     */
    private static final Map<String, String> ARROW_KEYS = Map.of(
            "\u001B[A", LineReader.UP_LINE_OR_HISTORY,
            "\u001B[B", LineReader.DOWN_LINE_OR_HISTORY,
            "\u001B[C", LineReader.FORWARD_CHAR,
            "\u001B[D", LineReader.BACKWARD_CHAR);

    TerminalLineSource(Terminal terminal) {
        this.reader = LineReaderBuilder.builder()
                .terminal(terminal)
                .appName("perseus")
                .option(LineReader.Option.DISABLE_EVENT_EXPANSION, true)
                .build();
        KeyMap<Binding> keys = reader.getKeyMaps().get(LineReader.MAIN);
        ARROW_KEYS.forEach((sequence, widget) -> keys.bind(new Reference(widget), sequence));
    }

    /**
     * Prepara o terminal do sistema para leitura com edição de linha.
     *
     * @return o terminal; deve ser fechado no fim, para repor o estado original
     * @throws IOException se o terminal não puder ser preparado
     */
    static Terminal openSystemTerminal() throws IOException {
        return TerminalBuilder.builder()
                .system(true)
                .dumb(false)
                .encoding(StandardCharsets.UTF_8)
                .build();
    }

    /**
     * Lê uma linha. Ctrl+C apaga a linha atual e mostra um novo prompt; Ctrl+D numa linha vazia
     * termina a entrada.
     */
    @Override
    public String readLine(String prompt) {
        while (true) {
            try {
                return reader.readLine(prompt);
            } catch (UserInterruptException e) {
                continue;
            } catch (EndOfFileException e) {
                return null;
            }
        }
    }
}

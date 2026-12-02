package pt.fc.harness.agent;

import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Registo de uma sessão do agente em {@code <projeto>/.perseus/logs/agent-<data-hora>.log}:
 * pedido, ferramentas pedidas, autorizações, resultados e resposta final. Serve para rastrear
 * o que o Gemini fez. A pasta {@code .perseus/} está no {@code .gitignore} do template.
 * A chave da API nunca chega a esta classe.
 */
public final class AgentLog implements Closeable {

    private static final DateTimeFormatter FILE_NAME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter LINE_TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_ENTRY_CHARS = 20_000;

    private final Path file;
    private final BufferedWriter writer;
    private final Clock clock;
    private boolean failed;

    private AgentLog(Path file, BufferedWriter writer, Clock clock) {
        this.file = file;
        this.writer = writer;
        this.clock = clock;
    }

    /**
     * Cria um novo ficheiro de log no projeto.
     *
     * @param projectRoot pasta real do projeto
     * @param clock relógio (fixo nos testes)
     * @return o log aberto
     * @throws IOException se não for possível criar o ficheiro ou se {@code .perseus} for um link simbólico
     */
    public static AgentLog open(Path projectRoot, Clock clock) throws IOException {
        Path perseus = projectRoot.resolve(".perseus");
        Path logs = perseus.resolve("logs");
        if (Files.isSymbolicLink(perseus) || Files.isSymbolicLink(logs)) {
            throw new IOException("A pasta .perseus/logs não pode ser um link simbólico.");
        }
        Files.createDirectories(logs);
        String name = "agent-" + LocalDateTime.now(clock).format(FILE_NAME);
        Path file = logs.resolve(name + ".log");
        for (int n = 2; Files.exists(file, LinkOption.NOFOLLOW_LINKS); n++) {
            file = logs.resolve(name + "-" + n + ".log");
        }
        BufferedWriter writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
        return new AgentLog(file, writer, clock);
    }

    /**
     * Ficheiro do log.
     *
     * @return o caminho
     */
    public Path file() {
        return file;
    }

    /**
     * Acrescenta uma entrada. Um erro de escrita não interrompe o agente, mas fica registado em
     * {@link #failed()} para o comando avisar o utilizador.
     *
     * @param kind tipo da entrada (por exemplo PEDIDO, FERRAMENTA, RESULTADO)
     * @param text conteúdo
     */
    public void write(String kind, String text) {
        String entry = text.length() > MAX_ENTRY_CHARS
                ? text.substring(0, MAX_ENTRY_CHARS) + System.lineSeparator() + "[... cortado no log]" : text;
        try {
            writer.write("[" + LocalDateTime.now(clock).format(LINE_TIME) + "] " + kind + System.lineSeparator());
            writer.write(entry.indent(2));
            writer.flush();
        } catch (IOException e) {
            failed = true;
        }
    }

    /**
     * Indica se alguma entrada não pôde ser escrita.
     *
     * @return {@code true} se o log está incompleto
     */
    public boolean failed() {
        return failed;
    }

    @Override
    public void close() throws IOException {
        writer.close();
    }
}

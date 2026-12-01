package pt.fc.harness.exec;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Implementação real de {@link ProcessRunner} baseada em {@link ProcessBuilder}.
 */
public final class SystemProcessRunner implements ProcessRunner {

    /** Máximo de caracteres de saída guardados; o resto é descartado para não esgotar a memória. */
    static final int MAX_OUTPUT_CHARS = 200_000;
    static final String TRUNCATED_NOTICE = "\n[saída truncada]";

    private static final long READER_JOIN_MILLIS = 5_000;

    @Override
    public ProcessResult run(List<String> command, Path workDir, Duration timeout) throws IOException {
        if (command.isEmpty()) {
            throw new IllegalArgumentException("O comando não pode ser vazio.");
        }
        ProcessBuilder builder = new ProcessBuilder(List.copyOf(command))
                // Caminho absoluto: um caminho relativo vazio ("") faria o ProcessBuilder falhar.
                .directory(workDir.toAbsolutePath().toFile())
                .redirectErrorStream(true);
        Process process = builder.start();
        // O processo não recebe input: fechar o stdin evita que fique à espera de dados.
        process.getOutputStream().close();

        OutputCollector collector = new OutputCollector(process.getInputStream());
        Thread readerThread = Thread.ofVirtual().start(collector);
        try {
            boolean finished = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                process.descendants().forEach(ProcessHandle::destroyForcibly);
                process.destroyForcibly();
                process.waitFor(READER_JOIN_MILLIS, TimeUnit.MILLISECONDS);
            }
            readerThread.join(READER_JOIN_MILLIS);
            int exitCode = finished ? process.exitValue() : -1;
            return new ProcessResult(exitCode, collector.text(), !finished);
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("Execução interrompida: " + command.get(0), e);
        }
    }

    /** Lê a saída do processo numa thread própria, para o processo nunca bloquear com o buffer cheio. */
    private static final class OutputCollector implements Runnable {

        private final InputStream stream;
        private final StringBuilder text = new StringBuilder();
        private boolean truncated;

        OutputCollector(InputStream stream) {
            this.stream = stream;
        }

        @Override
        public void run() {
            char[] buffer = new char[8192];
            try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                int read;
                while ((read = reader.read(buffer)) != -1) {
                    append(buffer, read);
                }
            } catch (IOException e) {
                append(("\n[erro a ler a saída: " + e.getMessage() + "]").toCharArray(), -1);
            }
        }

        private synchronized void append(char[] chars, int length) {
            int count = length < 0 ? chars.length : length;
            int room = MAX_OUTPUT_CHARS - text.length();
            if (count > room) {
                truncated = true;
            }
            text.append(chars, 0, Math.max(0, Math.min(count, room)));
        }

        synchronized String text() {
            return truncated ? text + TRUNCATED_NOTICE : text.toString();
        }
    }
}

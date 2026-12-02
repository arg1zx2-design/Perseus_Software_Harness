package pt.fc.harness.agent;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AgentLogTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-02T10:00:00Z"), ZoneOffset.UTC);

    @TempDir
    Path project;

    @Test
    void sessionsAtTheSameSecondGetDifferentFiles() throws IOException {
        try (AgentLog first = AgentLog.open(project, CLOCK); AgentLog second = AgentLog.open(project, CLOCK)) {
            assertNotEquals(first.file(), second.file());
            assertTrue(second.file().getFileName().toString().endsWith("-2.log"));
        }
    }

    @Test
    void longEntriesAreCut() throws IOException {
        try (AgentLog log = AgentLog.open(project, CLOCK)) {
            log.write("RESULTADO", "z".repeat(50_000));
            String text = Files.readString(log.file());
            assertTrue(text.contains("cortado no log"));
            assertTrue(text.length() < 25_000);
            assertFalse(log.failed());
        }
    }

    @Test
    void writingAfterCloseIsRecordedAsFailure() throws IOException {
        AgentLog log = AgentLog.open(project, CLOCK);
        log.close();
        log.write("X", "y");
        assertTrue(log.failed());
    }

    @Test
    void symbolicLinkLogFolderIsRefused() throws IOException {
        Path outside = Files.createDirectories(project.resolve("fora"));
        Files.createSymbolicLink(project.resolve(".perseus"), outside);
        assertThrows(IOException.class, () -> AgentLog.open(project, CLOCK));
    }
}

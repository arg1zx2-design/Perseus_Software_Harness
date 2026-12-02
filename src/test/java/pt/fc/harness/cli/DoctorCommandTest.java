package pt.fc.harness.cli;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static pt.fc.harness.exec.ScriptedProcessRunner.failed;
import static pt.fc.harness.exec.ScriptedProcessRunner.ok;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import picocli.CommandLine;
import pt.fc.harness.exec.ProcessRunner;
import pt.fc.harness.exec.ScriptedProcessRunner;
import pt.fc.harness.project.PerseusHome;

class DoctorCommandTest {

    private static final String SECRET = "AIza-valor-secreto-123";

    @TempDir
    Path temp;

    private final StringWriter out = new StringWriter();

    private int doctor(ProcessRunner runner, PerseusHome home, Map<String, String> env, int javaVersion) {
        Context context = new Context(home, runner, env, temp.resolve("m2"));
        CommandLine cmd = new CommandLine(new DoctorCommand(context, javaVersion));
        cmd.setOut(new PrintWriter(out));
        return cmd.execute();
    }

    private static PerseusHome realHome() {
        return PerseusHome.detect(null, Path.of(""));
    }

    /** Ambiente completo: git e Docker respondem; a imagem existe ou não. */
    private static ScriptedProcessRunner healthy(boolean imagePresent) {
        return new ScriptedProcessRunner((command, dir) -> {
            if (command.get(0).equals("git")) {
                return ok("git version 2.48.1\n");
            }
            if (command.contains("inspect")) {
                return imagePresent ? ok("sha256:abc") : failed("No such image");
            }
            return ok("29.1.3\n");
        });
    }

    @Test
    void everythingPresent() {
        int code = doctor(healthy(true), realHome(), Map.of("GOOGLE_API_KEY", SECRET), 21);

        assertEquals(0, code);
        String text = out.toString();
        assertTrue(text.contains("[OK]     Java 21"));
        assertTrue(text.contains("[OK]     git version 2.48.1"));
        assertTrue(text.contains("[OK]     Template em "));
        assertTrue(text.contains("[OK]     Docker 29.1.3 (serviço a correr)"));
        assertTrue(text.contains("presente"));
        assertTrue(text.contains("[OK]     Chave da Gemini API definida em GOOGLE_API_KEY"));
        assertTrue(text.contains("Tudo pronto"));
        assertTrue(text.contains("[OK]     Instruções do agente"));
        assertTrue(text.contains("[OK]     Modelo gemini-3.8-flash (Free Tier)"));
    }

    @Test
    void modelOutsideTheFreeTierIsAWarning() {
        assertEquals(0, doctor(healthy(true), realHome(), Map.of("GEMINI_MODEL", "gemini-4-carbon"), 21));
        assertTrue(out.toString().contains("[AVISO]  O modelo 'gemini-4-carbon'"));
    }

    @Test
    void neverPrintsTheApiKey() {
        doctor(healthy(true), realHome(), Map.of("GEMINI_API_KEY", SECRET), 21);
        assertFalse(out.toString().contains(SECRET));
        assertTrue(out.toString().contains("definida em GEMINI_API_KEY"));
    }

    @Test
    void missingKeyAndImageAreOnlyWarnings() {
        assertEquals(0, doctor(healthy(false), realHome(), Map.of(), 21));
        assertTrue(out.toString().contains("[AVISO]  Imagem perseus-runner:"));
        assertTrue(out.toString().contains("[AVISO]  Chave da Gemini API não definida"));
    }

    @Test
    void blankKeyCountsAsMissing() {
        doctor(healthy(true), realHome(), Map.of("GOOGLE_API_KEY", "  "), 21);
        assertTrue(out.toString().contains("não definida"));
    }

    @Test
    void oldJavaIsMissing() {
        assertEquals(1, doctor(healthy(true), realHome(), Map.of(), 17));
        assertTrue(out.toString().contains("[FALTA]  Java 17 encontrado"));
    }

    @Test
    void missingGitAndDockerAreReported() {
        ScriptedProcessRunner nothing = new ScriptedProcessRunner((c, d) -> {
            throw new IOException("Cannot run program");
        });
        assertEquals(1, doctor(nothing, realHome(), Map.of(), 21));
        assertTrue(out.toString().contains("[FALTA]  Git não encontrado"));
        assertTrue(out.toString().contains("[FALTA]  O Docker não está instalado"));
        assertTrue(out.toString().contains("Faltam requisitos"));
    }

    @Test
    void brokenGitAndStoppedDaemonAreReported() {
        ScriptedProcessRunner broken = new ScriptedProcessRunner((c, d) -> failed("erro"));
        assertEquals(1, doctor(broken, realHome(), Map.of(), 21));
        assertTrue(out.toString().contains("O git existe mas não respondeu"));
        assertTrue(out.toString().contains("serviço não responde"));
    }

    @Test
    void missingTemplateAndDockerfileAreReported() {
        PerseusHome empty = PerseusHome.detect(temp.toString(), Path.of(""));
        assertEquals(1, doctor(healthy(true), empty, Map.of(), 21));
        assertTrue(out.toString().contains("Template não encontrado"));
        assertTrue(out.toString().contains("Dockerfile não encontrado"));
        assertTrue(out.toString().contains("[AVISO]  Instruções do agente não encontradas"));
    }

    @Test
    void doctorIsRegisteredInTheCli() {
        Main.Io io = new Main.Io(new BufferedReader(new StringReader("")), new PrintWriter(out),
                new PrintWriter(new StringWriter()), false, false);
        Context context = new Context(realHome(), healthy(true), Map.of(), temp.resolve("m2"));
        assertEquals(0, Main.run(new String[] {"doctor"}, io, context));
        assertTrue(out.toString().contains("[OK]     Java"));
    }
}

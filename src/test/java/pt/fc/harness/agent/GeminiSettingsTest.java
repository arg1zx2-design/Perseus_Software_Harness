package pt.fc.harness.agent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class GeminiSettingsTest {

    @Test
    void missingKeyExplainsWhichVariablesToSet() {
        AgentException e = assertThrows(AgentException.class, () -> GeminiSettings.fromEnvironment(Map.of()));
        assertTrue(e.getMessage().contains("GOOGLE_API_KEY"));
        assertTrue(e.getMessage().contains("GEMINI_API_KEY"));
        assertTrue(e.getMessage().contains("não está configurada"));
    }

    @Test
    void blankKeyCountsAsMissing() {
        assertNull(GeminiSettings.apiKey(Map.of("GEMINI_API_KEY", "   ")));
    }

    @Test
    void googleKeyTakesPrecedenceLikeTheOfficialSdks() throws AgentException {
        GeminiSettings settings = GeminiSettings.fromEnvironment(
                Map.of("GOOGLE_API_KEY", "chave-google", "GEMINI_API_KEY", "chave-gemini"));
        assertEquals("chave-google", settings.apiKey());
    }

    @Test
    void geminiKeyIsUsedWhenGoogleKeyIsAbsent() throws AgentException {
        GeminiSettings settings = GeminiSettings.fromEnvironment(Map.of("GEMINI_API_KEY", " chave-gemini "));
        assertEquals("chave-gemini", settings.apiKey());
    }

    @Test
    void defaultModelIsFreeTierFlash() throws AgentException {
        assertEquals("gemini-3.8-flash", GeminiSettings.fromEnvironment(Map.of("GEMINI_API_KEY", "k")).model());
        assertTrue(GeminiSettings.FREE_TIER_MODELS.contains(GeminiSettings.DEFAULT_MODEL));
    }

    @Test
    void modelCanBeChosenAmongFreeTierModels() throws AgentException {
        assertEquals("gemini-3.5-flash-lite", GeminiSettings.model(Map.of("GEMINI_MODEL", "gemini-3.5-flash-lite")));
    }

    @Test
    void gemini4HydrogenIsInTheFreeTier() throws AgentException {
        assertEquals("gemini-4-hydrogen", GeminiSettings.model(Map.of("GEMINI_MODEL", "gemini-4-hydrogen")));
    }

    @Test
    void modelsOutsideTheFreeTierListAreRefused() {
        for (String paid : List.of("gemini-4-carbon", "gemini-4-argon", "gemini-4-neon", "gemini-3.1-pro-preview")) {
            AgentException e = assertThrows(AgentException.class,
                    () -> GeminiSettings.model(Map.of("GEMINI_MODEL", paid)), paid);
            assertTrue(e.getMessage().contains("Free Tier"));
        }
    }

    @Test
    void toStringNeverShowsTheKey() {
        String text = new GeminiSettings("AIza-segredo", "gemini-3.8-flash").toString();
        assertFalse(text.contains("AIza-segredo"));
        assertTrue(text.contains("***"));
    }
}

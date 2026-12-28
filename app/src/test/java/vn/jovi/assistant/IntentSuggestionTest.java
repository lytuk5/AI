package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class IntentSuggestionTest {
    @Test public void intentHasToShareTheConfiguredOrigin() {
        assertEquals("https://example.org/jovi/v1/intent",
                IntentSuggestion.endpoint("https://example.org/jovi/v1/question"));
        for (String bad : new String[]{"", "http://host/v1/question", "https://name@host/v1/question",
                "https://host/api", "https://host/?other=/v1/question"}) {
            assertEquals("", IntentSuggestion.endpoint(bad));
        }
    }

    @Test public void noDirectCommandCanComeBackFromCloud() {
        for (String bad : new String[]{null, "", "NONE", "CALL", "OPEN", "BATTERY then call", "Gọi Mai"})
            assertNull(IntentSuggestion.command(bad, true));
        for (boolean vi : new boolean[]{true, false}) {
            assertTrue(DeviceInput.isBattery(IntentSuggestion.command("BATTERY", vi)));
            assertEquals(DeviceInput.Kind.VOLUME_READ, DeviceInput.parse(IntentSuggestion.command("VOLUME", vi)).kind());
            for (String query : new String[]{"TIME","DATE","HELP"})
                assertEquals(QuestionRoute.valueOf(query), QuestionRoute.classify(IntentSuggestion.command(query, vi)));
            for (String music : new String[]{"MUSIC_CHILL", "MUSIC_FOCUS"}) {
                String phrase = IntentSuggestion.command(music, vi);
                assertTrue(phrase, YouTubeSearch.recognizes(phrase));
                assertNull(YouTubeSearch.searchAndPlay(phrase));
            }
        }
    }

    @Test public void noPrivateContentOrNegations() {
        for (String bad : new String[]{"", "  ", "gọi An", "nhắn cho An", "OTP 123456", "a@b.com",
                "code 1234", "read my messages", "ngân hàng", "đừng bật nhạc", "open my screen",
                "https://example.org", "x".repeat(241)}) assertFalse(bad, IntentSuggestion.allowed(bad));
        assertTrue(IntentSuggestion.allowed("Mình cần nhạc để học cho dễ tập trung"));
    }
}

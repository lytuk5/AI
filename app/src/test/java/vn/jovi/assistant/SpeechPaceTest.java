package vn.jovi.assistant;

import org.junit.Test;
import java.util.Locale;

import static org.junit.Assert.*;

public class SpeechPaceTest {
    private static final Locale VI = Locale.forLanguageTag("vi-VN");

    @Test public void previousPaceChoicesRetainTheirRatesAfterUpgrade() {
        assertEquals(82, SpeechPace.ratePercent(0, 0));
        assertEquals(100, SpeechPace.ratePercent(1, 0));
        assertEquals(118, SpeechPace.ratePercent(2, 0));
        assertEquals(100, SpeechPace.ratePercent(-1, 0));
        assertEquals(100, SpeechPace.ratePercent(3, 0));
    }

    @Test public void preciseRateOverridesTheLastPresetWithinAllowedLimits() {
        assertEquals(91, SpeechPace.ratePercent(2, 91));
        assertEquals(135, SpeechPace.ratePercent(0, 135));
        assertEquals(60, SpeechPace.ratePercent(2, -1));
        assertEquals(160, SpeechPace.ratePercent(1, 500));
    }

    @Test public void speechTimeoutLimitsStalledSamplesButAllowsSlowRepliesToFinish() {
        assertEquals(15_000L, SpeechPace.timeoutMillis(true, 60));
        assertEquals(30_000L, SpeechPace.timeoutMillis(false, 100));
        assertEquals(30_000L, SpeechPace.timeoutMillis(false, 0));
        assertEquals(50_000L, SpeechPace.timeoutMillis(false, 60));
        assertEquals(30_000L, SpeechPace.timeoutMillis(false, 160));
    }

    @Test public void voicesMustBeInstalledLocallyEvenWhenPreferred() {
        assertTrue(SpeechPace.eligible("vi", VI, "A", false, false));
        assertFalse(SpeechPace.eligible("vi", VI, "A", true, false));
        assertFalse(SpeechPace.eligible("vi", VI, "A", false, true));
        assertFalse(SpeechPace.eligible("vi", Locale.US, "A", false, false));
        assertFalse(SpeechPace.eligible("en", VI, "A", false, false));
    }

    @Test public void malformedVoiceEntriesAreIgnored() {
        assertFalse(SpeechPace.eligible("en", null, "test", false, false));
        assertFalse(SpeechPace.eligible("en", Locale.US, null, false, false));
        assertFalse(SpeechPace.eligible("en", Locale.US, "  ", false, false));
    }

    @Test public void selectedVoicePrecedesTheLocalAccentAndOtherFallbacks() {
        int selected = SpeechPace.priority("A", "A", "US", "GB");
        int sameRegion = SpeechPace.priority("A", "B", "US", "US");
        int otherRegion = SpeechPace.priority("A", "C", "US", "CA");
        assertTrue(selected < sameRegion);
        assertTrue(sameRegion < otherRegion);
        assertEquals(sameRegion, SpeechPace.priority("", "B", "US", "US"));
        assertEquals(otherRegion, SpeechPace.priority("", "C", "", ""));
    }
}

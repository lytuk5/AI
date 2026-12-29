package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public class BackgroundWakeTest {
    @Test public void vietnamesePackUsesACompleteSpokenPhrase() {
        WakeAlias vi = new WakeAlias("", VoicePack.VI);
        assertEquals(VoicePack.VI, vi.pack());
        for (String phrase : new String[]{"chô vi ơi", "chô vi chô vi", "hey chô vi",
                "hê chô vi", "jovi ơi", "hey jovi", "jovi jovi"}) {
            assertTrue(phrase, vi.matches(phrase));
        }
        for (String phrase : new String[]{"chô vi", "vi ơi", "chị ơi", "bạn ơi", "mẹ ơi",
                "trợ lý ơi", "cô vi ơi", "hey", "chô vi ơi [unk]", "chô vi ơi mở tin nhắn", "[unk]"}) {
            assertFalse(phrase, vi.matches(phrase));
        }
        assertEquals("Mở Zalo", vi.stripPrefix("Chô Vi ơi, Mở Zalo"));
        assertEquals("Mở Zalo", vi.stripPrefix("Hey Jovi! Mở Zalo"));
    }

    @Test public void renamedAssistantUsesOnlyTheSelectedNameAndBuiltInPhrases() {
        WakeAlias old = new WakeAlias("Luna", VoicePack.VI);
        WakeAlias next = new WakeAlias("Minh Anh", VoicePack.EN);
        assertEquals(VoicePack.VI, next.pack());
        assertTrue(old.matches("lu na ơi"));
        assertFalse(old.matches("cô vi ơi"));
        assertFalse(new WakeAlias("Luna", VoicePack.EN).matches("hey alexa"));
        assertFalse(old.sameAs(next));
        assertFalse(next.matches("lu na ơi"));
        assertFalse(next.matches("hey luna"));
        assertTrue(next.matches("minh anh ơi"));
        assertTrue(next.matches("minh anh minh anh"));
        assertTrue(next.matches("chô vi ơi"));
        assertFalse(next.matches("anh ơi"));
        assertTrue(next.sameAs(new WakeAlias(" MINH ANH ", VoicePack.VI)));
        assertEquals("Gọi cho mẹ", next.stripPrefix("Minh Anh ơi, Gọi cho mẹ"));
        assertEquals("Gọi cho Minh Anh", next.stripPrefix("Gọi cho Minh Anh"));
        assertFalse(WakeAlias.supports("minh [unk]"));
        assertFalse(WakeAlias.supports("ngọc anh mở"));
        assertFalse(WakeAlias.supports("minh minh"));
    }

    @Test public void onlyJovisAmbiguousFirstSyllableGetsTheLowerFloor() {
        assertTrue(WakeAlias.validSyllable("chô", -1, 0, 0.25, 0.74));
        assertFalse(WakeAlias.validSyllable("chô", -1, 0, 0.25, 0.69));
        assertFalse(WakeAlias.validSyllable("chô", -1, 0, 0.01, 0.74));
        assertFalse(WakeAlias.validSyllable("chô", 1, 2, 2.25, 0.74));
        assertFalse(WakeAlias.validSyllable("vi", -1, 0, 0.25, 0.74));
        assertFalse(WakeAlias.validSyllable("linh", -1, 0, 0.25, 0.74));
    }

    @Test public void packChangesRefreshTheDetectorAndNeverInsertUnknownNames() {
        assertFalse(new WakeAlias("Jovi", VoicePack.VI).sameAs(new WakeAlias("Jovi", VoicePack.EN)));
        assertEquals(VoicePack.EN, new WakeAlias("Jarvis", VoicePack.VI).pack());
        assertEquals(VoicePack.VI, new WakeAlias("Linh", VoicePack.EN).pack());
        assertTrue(new WakeAlias("Linh").matches("linh ơi"));
        assertTrue(new WakeAlias("invalid alias", VoicePack.VI).sameAs(new WakeAlias("", VoicePack.VI)));
    }

    @Test public void notificationMustBeGenuineCurrentAndUsedOnce() {
        WakeRequest request = new WakeRequest();
        assertFalse(request.consume(null, 20, 1));
        String first = request.issue(20, 1);
        String latest = request.issue(30, 1);
        assertFalse(request.consume(first, 31, 1));
        assertFalse(request.consume("forged", 31, 1));
        assertFalse(request.consume(null, 31, 1));
        assertTrue(request.consume(latest, 31, 1));
        assertFalse(request.consume(latest, 32, 1));
    }

    @Test public void pendingActionsExpireOnTimeoutStopOrAnotherTurn() {
        WakeRequest request = new WakeRequest();
        assertFalse(request.consume(request.issue(100, 1), 99, 1));
        assertFalse(request.consume(request.issue(100, 1), 100 + WakeRequest.LIFETIME_MS, 1));
        assertFalse(request.consume(request.issue(100, 1), 101, 2));
        String stopped = request.issue(100, 3);
        request.clear();
        assertFalse(request.consume(stopped, 101, 3));
    }

    @Test public void vietnameseAliasKeepsIndependentJoviDetector() {
        WakeAlias custom = new WakeAlias("Luna", VoicePack.VI);
        WakeAlias defaults = custom.separateDefault();
        assertNotNull(defaults);
        assertTrue(defaults.matches("chô vi ơi"));
        assertTrue(defaults.matches("chô vi chô vi"));
        assertFalse(defaults.matches("lu na ơi"));
        assertFalse(defaults.matches("cô vi ơi"));
        assertTrue(custom.matches("lu na ơi"));
        assertNull(defaults.separateDefault());
        assertNull(new WakeAlias("Luna", VoicePack.EN).separateDefault());
    }
}

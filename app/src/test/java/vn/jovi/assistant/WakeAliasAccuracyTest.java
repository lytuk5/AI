package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public final class WakeAliasAccuracyTest {
    private final WakeAlias vi = new WakeAlias("", VoicePack.VI);

    private static WakeAlias.Word[] timed(String text) {
        String[] tokens = text.split(" ");
        WakeAlias.Word[] words = new WakeAlias.Word[tokens.length];
        for (int i = 0; i < words.length; i++) {
            words[i] = new WakeAlias.Word(tokens[i], 10 + i * .25, 10 + (i + 1) * .25, .98);
        }
        return words;
    }

    @Test public void renamingAndSplitSyllablesUseCanonicalVietnamese() {
        var legacy = new WakeAlias("  MA\u0302Y  ", VoicePack.VI);
        assertTrue(legacy.sameAs(vi));
        assertFalse(WakeAlias.supports("Mây"));
        assertFalse(legacy.matches("mây ơi"));
        assertFalse(legacy.matches("hây mây"));
        assertFalse(legacy.matches("mây mây"));
        assertTrue(legacy.matches("jovi ơi"));
        var canary = new WakeAlias("  TU\u0301  ", VoicePack.EN);
        assertTrue(canary.sameAs(new WakeAlias("Tú", VoicePack.VI)));
        assertTrue(canary.matches("tú ơi"));
        for (String other : new String[]{"mẹ ơi", "mệ ơi", "mi ơi", "mai mai", "lu na ơi", "tú", "tú vi"})
            assertFalse(other, canary.matches(other));
        assertTrue(new WakeAlias("Minh   Anh").matches("minh anh ơi"));
        assertEquals("Gọi cho mẹ", canary.stripPrefix("Tu\u0301 ơi… Gọi cho mẹ"));
        assertEquals("Mở Zalo", new WakeAlias("Luna", VoicePack.VI).stripPrefix("Lu na ơi, Mở Zalo"));
    }

    @Test public void unaccentedNamesRequireOneCanonicalSpelling() {
        var tu = new WakeAlias(" Tu ", VoicePack.EN);
        assertEquals(VoicePack.VI, tu.pack());
        assertTrue(tu.sameAs(new WakeAlias("Tú")));
        assertTrue(tu.matches("tú ơi"));
        assertEquals("Mở đồng hồ", tu.stripPrefix("Tu ơi, Mở đồng hồ"));
        assertEquals("Gọi Tu ơi", tu.stripPrefix("Gọi Tu ơi"));
        assertTrue(new WakeAlias("Duc").sameAs(new WakeAlias("Đức")));
        assertTrue(new WakeAlias("Bao\u00a0 Anh").matches("bảo anh ơi"));
        assertTrue(WakeAlias.supports("Hà"));
        assertTrue(WakeAlias.supports("Hạ"));
        for (String ambiguous : new String[]{"Ha", "Ha Anh", "Tu Tú", "Tu [unk]", "Tu mở Zalo"}) {
            assertFalse(ambiguous, WakeAlias.supports(ambiguous));
        }
        assertEquals("Ha ơi, mở lịch", new WakeAlias("Hà").stripPrefix("Ha ơi, mở lịch"));
    }

    @Test public void renamedAssistantRequiresIndependentVerificationForJovi() {
        var custom = new WakeAlias("Luna", VoicePack.VI);
        var fallback = custom.separateDefault();
        assertNotNull(fallback);
        for (String phrase : new String[]{"chô vi ơi", "chô vi chô vi", "hê chô vi", "khi chô vi"}) {
            assertEquals(phrase, -1, custom.validatedBoundary(phrase, timed(phrase), false), 0);
            assertTrue(phrase, fallback.validatedBoundary(phrase, timed(phrase), false) > 0);
        }
        String question = "chô vi ơi mấy giờ";
        assertEquals(-1, custom.validatedBoundary(question, timed(question), true), 0);
        assertEquals(10.75, fallback.validatedBoundary(question, timed(question), true), 0);
        String call = "lu na ơi";
        assertEquals(10.75, custom.validatedBoundary(call, timed(call), false), 0);
        assertEquals(-1, fallback.validatedBoundary(call, timed(call), false), 0);
    }

    @Test public void verificationUsesTheSelectedVietnameseCallAndItsActualDuration() {
        var one = new WakeAlias("Linh", VoicePack.VI);
        var two = new WakeAlias("Minh Anh", VoicePack.VI);
        String shortCall = "linh ơi mấy giờ";
        String longCall = "minh anh ơi mấy giờ";
        assertTrue(one.startsWithCall(shortCall));
        assertFalse(one.startsWithCall(longCall));
        assertTrue(two.startsWithCall(longCall));
        assertFalse(two.startsWithCall(shortCall));
        assertFalse(new WakeAlias("Luna", VoicePack.EN).startsWithCall("luna ơi mấy giờ"));
        assertEquals(10.50, one.validatedBoundary(shortCall, timed(shortCall), true), 0);
        assertEquals(10.75, two.validatedBoundary(longCall, timed(longCall), true), 0);
        for (String invalid : new String[]{"linh ơi", "linh ơi [unk]", "linh ơi linh ơi mấy giờ",
                "linh ơi chô vi ơi mấy giờ", "alo alo", "người ơi", "mẹ ơi"}) {
            assertEquals(invalid, -1, one.validatedBoundary(invalid, timed(invalid), true), 0);
        }
    }

    @Test public void naturalDefaultSpellingsPreserveCommandAndDoNotMatchBySubstring() {
        assertTrue(vi.matches("giô vi ơi"));
        assertTrue(vi.matches("giô vi giô vi"));
        assertTrue(vi.matches("hey giô vi"));
        assertFalse(vi.matches("giô vi"));
        assertFalse(vi.matches("cô vi ơi"));
        assertFalse(vi.matches("khi chơi gì"));
        assertEquals("Bây giờ là mấy giờ?", vi.stripPrefix("Hey Jovi ơi, Bây giờ là mấy giờ?"));
        assertEquals("Gọi ông", vi.stripPrefix("Hê Giô-Vi! Gọi ông"));
        assertEquals("Gửi Jovi ơi", vi.stripPrefix("Gửi Jovi ơi"));
        assertEquals("Hey Jovian", vi.stripPrefix("Hey Jovian"));
        assertEquals("Chị Vi ơi", vi.stripPrefix("Chị Vi ơi"));
    }

    @Test public void acousticHeyIsStrictAndUnavailableForCombinedCommands() {
        String phrase = "khi chô vi";
        var words = timed(phrase);
        assertTrue(vi.validatedBoundary(phrase, words, false) > 0);
        words[0] = new WakeAlias.Word("khi", 10, 10.25, .89);
        assertEquals(-1, vi.validatedBoundary(phrase, words, false), 0);
        assertEquals(-1, new WakeAlias("", VoicePack.EN).validatedBoundary(phrase, timed(phrase), false), 0);
        String combined = phrase + " bây giờ";
        assertEquals(-1, vi.validatedBoundary(combined, timed(combined), true), 0);
    }

    @Test public void sameUtteranceReturnsOnlyAnAbsoluteTimestamp() {
        String s = "chô vi ơi vi trợ lý trợ";
        var words = timed(s);
        assertEquals(10.75, vi.validatedBoundary(s, words, true), 0);
        assertEquals(-1, vi.validatedBoundary(s, words, false), 0);
        String l = "lu na ơi bạn ơi";
        WakeAlias luna = new WakeAlias("Luna", VoicePack.VI);
        assertEquals(10.75, luna.validatedBoundary(l, timed(l), true), 0);
        assertEquals(-1, vi.validatedBoundary(l, timed(l), true), 0);
        assertEquals(-1, vi.commandStartSeconds(null), 0);
    }

    @Test public void ambiguousOrIncompleteSpeechNeverAuthorizesCombinedAudio() {
        for (String phrase : new String[]{"chô vi ơi", "chô vi ơi [unk]", "chô vi ơi vi",
                "chô vi ơi chô vi ơi", "chô vi ơi hey chô vi mở", "bạn ơi chô vi ơi giờ",
                "cô vi ơi mấy giờ", "lu na ơi mấy giờ", "chô vi mấy giờ"}) {
            assertEquals(phrase, -1, vi.validatedBoundary(phrase, timed(phrase), true), 0);
        }
        String s = "chô vi ơi mấy giờ";
        var words = timed(s);
        words[0] = new WakeAlias.Word("chô", 10, 10.25, .81);
        assertEquals(-1, vi.validatedBoundary(s, words, true), 0);
        words = timed(s);
        words[2] = new WakeAlias.Word("ơi", 10.49, 10.75, .99);
        assertEquals(-1, vi.validatedBoundary(s, words, true), 0);
        words = timed(s);
        for (var invalid : new WakeAlias.Word[]{
                new WakeAlias.Word("giờ", 11, Double.NaN, .96),
                new WakeAlias.Word("giờ", 11, 11.25, Double.NaN),
                new WakeAlias.Word("giờ", 11.61, 11.85, .99),
                new WakeAlias.Word("giờ", 11, 22, .99),
                new WakeAlias.Word("khác", 11, 11.25, .95),
                null}) {
            words[4] = invalid;
            assertEquals(-1, vi.validatedBoundary(s, words, true), 0);
        }
    }
}

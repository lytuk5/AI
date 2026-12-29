package vn.jovi.assistant;

import org.junit.Test;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;
import static vn.jovi.assistant.SpeechCorrectionRules.*;

public class SpeechCorrectionRulesTest {
    private static final String MISHEARD = "tin còn bao nhiêu";
    private static final Map<String, ?> PREFS = Map.of(ENABLED, true, MISHEARD, "BATTERY");

    @Test public void doesNothingBeforeOptInOrWhilePaused() {
        assertEquals(MISHEARD, resolve(Map.of(), MISHEARD, true));
        assertEquals(MISHEARD, resolve(Map.of(MISHEARD, "BATTERY"), MISHEARD, true));
        assertEquals(MISHEARD, resolve(Map.of(ENABLED, false, MISHEARD, "BATTERY"), MISHEARD, true));
        assertFalse(canSave(Map.of(), MISHEARD));
        assertFalse(canSave(Map.of(ENABLED, false), MISHEARD));
        assertNull(lookup(PREFS, null));
    }

    @Test public void wholeUtteranceMatchesDespiteCaseSpacingAndCanonicalUnicode() {
        String raw = Normalizer.normalize("  Jovi, TIN  CÒN bao nhiêu? ", Normalizer.Form.NFD);
        assertEquals(MISHEARD, key(raw));
        assertEquals(Topic.BATTERY, lookup(PREFS, raw));
        assertEquals("Pin còn bao nhiêu?", resolve(PREFS, raw, true));
        assertEquals("Battery level", resolve(PREFS, raw, false));
    }

    @Test public void neverReplacesSubstringsOrFoldsDistinctTones() {
        for (String phrase : List.of("tín còn bao nhiêu", "tin con bao nhieu", "tin còn bao nhiêu vậy",
                "còn bao nhiêu", "nhắn mẹ tin còn bao nhiêu", "tin còn bao nhiêu rồi gọi mẹ",
                "tin còn bao nhiêu và mấy giờ rồi", "đừng hỏi tin còn bao nhiêu", "tin còn bao nhiêu! hủy"))
            assertEquals(phrase, resolve(PREFS, phrase, true));
    }

    @Test public void acceptsVietnameseAndEnglishReadOnlyCorrections() {
        assertEquals(Topic.BATTERY, change(MISHEARD, "máy còn bao nhiêu phần trăm pin"));
        assertEquals(Topic.BATTERY, change("what is my batter level", "battery level"));
        assertEquals(Topic.VOLUME, change("an lượng bao nhiêu", "Âm lượng hiện tại"));
        assertEquals(Topic.TIME, change("mấy giò rồi", "Bây giờ là mấy giờ?"));
        assertEquals(Topic.DATE, change("hôn nay là thứ mấy", "Hôm nay ngày mấy?"));
        for (Topic target : Topic.values()) {
            assertEquals(target, topic(target.command(true)));
            assertEquals(target, topic(target.command(false)));
        }
    }

    @Test public void noChangeDoesNotEnrollThePhrase() {
        assertNull(change("Mấy giờ rồi?", "mấy giờ rồi"));
        assertNull(change(MISHEARD, null));
        assertNull(change(null, "Mấy giờ rồi?"));
    }

    @Test public void rejectsAmbiguousFragmentsInvisibleMarkersAndCompoundPhrases() {
        for (String text : List.of("cho mình hỏi", "cái nào", "what is it", "tin còn bao nhiêu\uFE0F",
                "tin còn bao nhiêu rồi mấy giờ", "pin còn bao nhiêu rồi xem âm lượng",
                "mấy giờ rồi và hôm nay ngày mấy", "how much battery and what time is it")) {
            assertNull(text, key(text));
        }
    }

    @Test public void noSensitiveSourceOrCancellationCanBeLearned() {
        for (String text : List.of("đồng ý", "xác nhận", "có", "dừng", "hủy", "không cần nữa", "stop",
                "nhắn tin cho tôi", "gọi mẹ", "tin nhắn bao nhiêu", "mở camera", "tắt đèn pin",
                "bao nhiêu tiền", "pin 1234", "mã PIN bao nhiêu", "bao nhiêu OTP", "check my password",
                "đừng xem pin", "don't check volume", "tin còn bao nhiêu\n", "bao nhiêu\u200btin",
                "mấy giờ rồi; xác nhận", "mấy giờ rồi ".repeat(12))) {
            assertNull(text, key(text));
            assertNull(text, change(text, "Mấy giờ rồi?"));
            assertFalse(text, canSave(PREFS, text));
        }
    }

    @Test public void cannotTurnAQuestionIntoAnActionOrAnOnlineLookup() {
        for (String text : List.of("hủy", "đồng ý", "có", "dừng", "mở YouTube", "bật đèn pin",
                "gọi mẹ", "mấy giờ rồi rồi nhắn mẹ", "âm lượng 50%", "quên nhạc yêu thích",
                "thời tiết hôm nay ở Hà Nội", "What time is it and call mom", "help", "your name",
                "what is my pin", "confirm", "open calendar", "send a message", "read the screen"))
            assertNull(text, change(MISHEARD, text));
    }

    @Test public void untrustedStoredDataIsNeverDispatched() {
        for (Object value : List.of("call mom", "MUSIC_CHILL", "VOLUME_UP", "CONFIRM", true, 123))
            assertEquals(MISHEARD, resolve(Map.of(ENABLED, true, MISHEARD, value), MISHEARD, true));
        assertEquals("hủy", resolve(Map.of(ENABLED, true, "hủy", "DATE"), "hủy", true));
        assertEquals("gọi mẹ", resolve(Map.of(ENABLED, true, "gọi mẹ", "TIME"), "gọi mẹ", true));
    }

    @Test public void deletingPausingOrChangingATopicTakesEffectOnNextLookup() {
        var prefs = new HashMap<String, Object>(PREFS);
        prefs.put(MISHEARD, "TIME");
        assertEquals(Topic.TIME, lookup(prefs, MISHEARD));
        prefs.put(ENABLED, false);
        assertNull(lookup(prefs, MISHEARD));
        prefs.put(ENABLED, true);
        assertEquals(Topic.TIME, lookup(prefs, MISHEARD));
        prefs.remove(MISHEARD);
        assertNull(lookup(prefs, MISHEARD));
        prefs.clear();
        assertNull(lookup(prefs, MISHEARD));
    }

    @Test public void fullStoreAllowsEditsButNeverSilentlyEvictsAnotherPhrase() {
        var prefs = new HashMap<String, Object>(PREFS);
        for (int i = 1; i < LIMIT; i++) prefs.put("key" + i, "TIME");
        assertFalse(canSave(prefs, "mấy giò rồi"));
        assertTrue(canSave(prefs, MISHEARD));
        prefs.remove("key1");
        assertTrue(canSave(prefs, "mấy giò rồi"));
        assertFalse(canSave(prefs, "gọi mẹ"));
    }

    @Test public void correctedPhrasesRouteOnlyToLocalQueriesInBothLanguages() {
        for (boolean vi : List.of(true, false)) {
            assertEquals(DeviceInput.Kind.BATTERY, DeviceInput.parse(Topic.BATTERY.command(vi)).kind());
            assertEquals(DeviceInput.Kind.VOLUME_READ, DeviceInput.parse(Topic.VOLUME.command(vi)).kind());
            assertEquals(QuestionRoute.TIME, QuestionRoute.classify(Topic.TIME.command(vi)));
            assertEquals(QuestionRoute.DATE, QuestionRoute.classify(Topic.DATE.command(vi)));
        }
    }
}

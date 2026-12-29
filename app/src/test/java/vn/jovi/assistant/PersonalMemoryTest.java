package vn.jovi.assistant;

import org.junit.Test;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import vn.jovi.assistant.PersonalMemory.Request;
import vn.jovi.assistant.PersonalMemory.State;
import static vn.jovi.assistant.PersonalMemory.Mode.*;
import static vn.jovi.assistant.PersonalMemory.parse;
import static org.junit.Assert.*;

public class PersonalMemoryTest {
    private static final long DAY = LocalDate.of(2028, 2, 29).toEpochDay();

    private static State start() {
        return State.from(Map.of()).edited(new Request(ENABLE), DAY);
    }

    @Test public void onlyTheProfileCanGrantConsent() {
        var off = State.from(Map.of());
        assertFalse(off.enabled());
        assertTrue(off.empty());
        for (var text : List.of("Ghi nhớ âm lượng 35 phần trăm", "Nhớ mình thích nhạc jazz")) {
            assertNull(off.edited(parse(text), DAY));
        }
        for (var text : List.of("bật ghi nhớ sở thích", "turn on preferences",
                "bật ghi nhớ rồi ghi nhớ âm lượng 55", "yes", "đồng ý")) {
            var req = parse(text);
            assertTrue(text, req == null || req.mode() != ENABLE);
        }
    }

    @Test public void volumeUsesTheDeviceGrammarAndTheRightRange() {
        for (var text : List.of("Jovi, ghi nhớ âm lượng 35 phần trăm nhé", "Lưu mức âm lượng là 35%",
                "Ghi nhớ âm lượng yêu thích của mình là ba mươi lăm phần trăm",
                "Save my media volume at 35 percent", "Remember my preferred volume is 35%")) {
            assertEquals(text, Request.volume(35), parse(text));
        }
        assertEquals(Request.volume(0), parse("nhớ âm lượng 0%"));
        assertEquals(Request.volume(100), parse("ghi nhớ âm lượng một trăm phần trăm"));
        for (var text : List.of("ghi nhớ âm lượng 101%", "ghi nhớ âm lượng -5%", "lưu âm lượng",
                "remember volume 45.5%", "remember volume 30 or 60", "ghi nhớ âm lượng 30 rồi gọi An")) {
            assertEquals(text, INVALID, parse(text).mode());
        }
        assertNull(start().edited(Request.volume(105), DAY));
        assertNull(start().edited(Request.volume(-1), DAY));
    }

    @Test public void ambiguousWordsAndDatesFailClosed() {
        assertNull(parse("Đừng âm lượng đã lưu"));
        assertNull(parse("Dừng âm lượng đã lưu"));
        assertNull(parse("dung am luong da luu"));
        assertEquals(APPLY_VOLUME, parse("Dùng âm lượng đã lưu").mode());
        assertTrue(PersonalMemory.savedDate(DAY, java.util.Locale.US).contains("2028"));
        assertTrue(PersonalMemory.savedDate(DAY, java.util.Locale.forLanguageTag("vi")).contains("2028"));
        assertTrue(PersonalMemory.savedDate(PersonalMemory.NO_DATE, java.util.Locale.US).isEmpty());
        assertTrue(PersonalMemory.savedDate(Long.MAX_VALUE, java.util.Locale.US).isEmpty());
    }

    @Test public void ordinaryCommandsAndSensitiveOrCompoundTextNeverSave() {
        for (var text : List.of("đặt âm lượng 35%", "cho mình nghe nhạc jazz", "mở YouTube", "đừng dùng âm lượng đã lưu",
                "đừng ghi nhớ âm lượng 50%", "nhắn An ghi nhớ âm lượng 50%", "tôi thích nhạc rock",
                "ghi chú ghi nhớ âm lượng 50%", "remember my password is 123456", "Ghi nhớ tôi thích nhạc jazz và gọi An",
                "ghi nhớ số điện thoại của tôi", "lưu âm lượng 35% rồi nhắn An", "mở nhạc như hôm qua rồi gọi Nam",
                "đặt âm lượng như hôm qua và bật đèn pin", "nhớ âm lượng 50% kèm OTP 9876",
                "Nhớ mình thích nhạc jazz rồi gọi An", "Remember I like jazz and play music like yesterday")) {
            Request req = parse(text);
            assertTrue(text, req == null || req.mode() == INVALID);
        }
        assertNull(parse(null));
        assertNull(parse("ghi nhớ âm lượng " + "5".repeat(500)));
    }

    @Test public void clearAndDisableRemoveBothPresetsAndTheirDates() {
        var full = start().edited(parse("Ghi nhớ âm lượng 12%"), DAY)
                .edited(parse("Nhớ mình thích nhạc jazz"), DAY);
        assertEquals(MusicMemory.Genre.JAZZ, full.genre());
        assertEquals(12, full.percent());
        var cleared = full.edited(parse("Xóa tất cả sở thích đã lưu"), DAY + 1);
        assertEquals(start(), cleared);
        var disabled = full.edited(new Request(DISABLE), DAY + 1);
        assertEquals(State.from(Map.of()), disabled);
        assertEquals(start(), disabled.edited(new Request(ENABLE), DAY + 2));
        assertNull(cleared.resolve(APPLY_VOLUME, DAY + 1, true));
        assertNull(disabled.resolve(PLAY_MUSIC, DAY + 1, false));
    }

    @Test public void yesterdayRefersToLastExplicitSaveAndNeverAnArbitraryLastCommand() {
        var music = start().edited(parse("Remember I like jazz"), DAY);
        var both = music.edited(parse("Lưu âm lượng 45"), DAY + 1);
        assertEquals(CLARIFY, parse("như hôm qua").mode());
        assertEquals(CLARIFY, parse("Làm lại như hôm qua").mode());
        assertNull(both.resolve(CLARIFY, DAY + 1, true));
        assertNull(both.resolve(YESTERDAY_VOLUME, DAY + 1, true));
        assertNull(both.resolve(YESTERDAY_MUSIC, DAY + 2, false));
        assertNull(both.resolve(YESTERDAY_VOLUME, DAY, false));
        assertEquals(MusicMemory.Genre.JAZZ.query(), both.resolve(parse("bật nhạc như hôm qua").mode(), DAY + 1, true));
        assertEquals("Đặt âm lượng 45%", both.resolve(parse("đặt âm lượng như hôm qua").mode(), DAY + 2, true));
        assertEquals("Set volume to 45%", both.resolve(parse("set volume like yesterday").mode(), DAY + 2, false));
        assertEquals(YESTERDAY_MUSIC, parse("play music like yesterday").mode());
        var changed = both.edited(Request.volume(70), DAY + 2);
        assertNull(changed.resolve(YESTERDAY_VOLUME, DAY + 2, false));
        assertEquals("Set volume to 70%", changed.resolve(APPLY_VOLUME, DAY + 2, false));
    }

    @Test public void oldGenreIsDormantAndUnknownTimeNeverMeansYesterday() {
        var legacy = State.from(Map.of("genre", "JAZZ"));
        assertFalse(legacy.enabled());
        assertNull(legacy.resolve(PLAY_MUSIC, DAY, true));
        assertTrue(legacy.edited(new Request(CLEAR), DAY).empty());
        var optedIn = legacy.edited(new Request(ENABLE), DAY);
        assertEquals(MusicMemory.Genre.JAZZ.query(), optedIn.resolve(PLAY_MUSIC, DAY, true));
        assertNull(optedIn.resolve(YESTERDAY_MUSIC, DAY, true));
        var corrupt = State.from(Map.of("genre", "play arbitrary text", "preferences_enabled", true,
                "media_percent", 250, "genre_saved_day", DAY, "media_saved_day", DAY));
        assertTrue(corrupt.empty());
        assertNull(corrupt.resolve(YESTERDAY_MUSIC, DAY + 1, true));
        assertNull(corrupt.resolve(YESTERDAY_VOLUME, DAY + 1, true));
    }

    @Test public void everyGeneratedActionIsReviewedInAnExistingCommandFlow() {
        assertEquals(APPLY_VOLUME, parse("Đặt âm lượng đã lưu").mode());
        assertEquals(APPLY_VOLUME, parse("Set my saved volume").mode());
        assertEquals(PLAY_MUSIC, parse("Bật nhạc yêu thích").mode());
        assertEquals(SHOW, parse("Bạn nhớ gì về tôi?").mode());
        assertEquals(SHOW, parse("What do you remember about me?").mode());
        assertEquals(SHOW_VOLUME, parse("Âm lượng đã lưu là bao nhiêu?").mode());
        assertEquals(SHOW_MUSIC, parse("Mình thích nhạc gì?").mode());
        assertEquals(FORGET_MUSIC, parse("Quên nhạc yêu thích").mode());
        assertEquals(FORGET_VOLUME, parse("Quên âm lượng đã lưu").mode());
        for (int percent = 0; percent <= 100; percent++) {
            State state = start().edited(Request.volume(percent), DAY);
            for (boolean vi : new boolean[] {true, false}) {
                String command = state.resolve(APPLY_VOLUME, DAY + 100, vi);
                assertNull(parse(command));
                assertEquals(new DeviceInput(DeviceInput.Kind.VOLUME_SET, percent), DeviceInput.parse(command));
            }
        }
        for (var genre : MusicMemory.Genre.values()) {
            var state = start().edited(Request.music(genre), DAY);
            String command = state.resolve(PLAY_MUSIC, DAY, true);
            assertNull(parse(command));
            assertTrue(YouTubeSearch.recognizes(command));
            assertFalse(YouTubeSearch.unsafe(command));
        }
    }

    @Test public void perItemErasurePreservesTheOtherPreference() {
        var full = start().edited(Request.music(MusicMemory.Genre.JAZZ), DAY).edited(Request.volume(50), DAY);
        var volume = full.edited(parse("Forget my music preference"), DAY + 1);
        var music = full.edited(parse("Forget my saved volume"), DAY + 1);
        assertEquals(start().edited(Request.volume(50), DAY), volume);
        assertEquals(start().edited(Request.music(MusicMemory.Genre.JAZZ), DAY), music);
    }
}

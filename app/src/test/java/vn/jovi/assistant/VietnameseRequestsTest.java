package vn.jovi.assistant;

import java.text.Normalizer;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import org.junit.Test;

import static org.junit.Assert.*;
import static vn.jovi.assistant.DeviceInput.Kind.*;

public class VietnameseRequestsTest {
    private static String rewrite(String phrase) {
        return NaturalPhrases.rewrite(CommandSession.request(phrase));
    }

    private static void check(DeviceInput.Kind kind, String... phrases) {
        for (var phrase : phrases) {
            String action = rewrite(phrase);
            assertEquals(phrase, new DeviceInput(kind, -1), DeviceInput.parse(action));
            assertFalse(phrase, CommandSession.simpleLaunch(action));
            assertNull(phrase, ShortDialogue.topicOf(action));
            assertFalse(phrase, ClockInput.valid(action));
            assertEquals(phrase, action, rewrite(action));
        }
    }

    @Test public void volumeUsesOnlyOneRelativeMediaStep() {
        check(VOLUME_DOWN, "Nhạc lớn quá", "Âm lượng quá cao", "Jovi ơi, nhạc to quá rồi!", "Tiếng nhạc hơi lớn",
                "Âm thanh đang quá ồn", "nho tieng xuong mot chut", "Nhỏ tiếng lại",
                "Nhỏ tiếng xuống một chút", "Cho nhạc nhỏ lại một xíu giúp mình",
                "Bạn giảm tiếng nhạc xuống 1 nấc được không?", "Hạ âm lượng nhạc xuống tí đi");
        check(VOLUME_UP, "Nhạc nhỏ quá", "Âm lượng hơi thấp", "Tiếng loa bé quá", "Âm lượng hơi nhỏ",
                "nhac qua nho", "Cho tiếng nhạc to lên chút đi", "Tăng tiếng video lên một tí");
    }

    @Test public void brightnessIsSeparateFromFlashlightAndVolume() {
        check(BRIGHTNESS_UP, "Màn hình tối quá", "Độ sáng màn hình thấp quá", "Jovi ơi, màn hình máy hơi tối",
                "Màn hình điện thoại đang quá mờ", "man hinh toi qua roi",
                "Bạn có thể cho màn hình sáng hơn một chút được không?", "Tăng sáng màn hình lên tí");
        check(BRIGHTNESS_DOWN, "Màn hình sáng quá", "Độ sáng cao quá", "Màn hình điện thoại hơi chói",
                "Làm màn hình tối hơn một chút", "Giảm độ sáng màn hình xuống một nấc nhé");
        assertEquals(TORCH_ON, DeviceInput.parse(rewrite("Tối quá, bật đèn pin cho tôi")).kind());
    }

    @Test public void wakeMeIsAnAlarmWithAnExplicitDayNotAPhoneCall() {
        var expected = new ClockInput.Alarm(LocalTime.of(7, 0), ClockInput.Day.TOMORROW);
        for (String phrase : new String[] {"Mai 7 giờ nhớ gọi tôi dậy", "Mai 7h, gọi mình dậy nhé", "Ngày mai, lúc 7 giờ nhớ gọi tôi dậy nhé",
                "Jovi ơi, sáng mai lúc bảy giờ, nhớ đánh thức mình với",
                "mai bay gio nho goi toi day", "Gọi tôi dậy vào lúc 7 giờ sáng ngày mai",
                "Nhớ đánh thức em lúc 07:00 ngày mai nhé", "Mai gọi mình dậy lúc bảy giờ",
                "Sáng mai đặt báo thức cho anh lúc bảy giờ sáng", "7 giờ sáng mai gọi tớ dậy"}) {
            var action = rewrite(phrase);
            assertTrue(phrase, ClockInput.handles(action));
            assertFalse(phrase, Communication.handles(action));
            assertEquals(phrase, expected, ClockInput.requestedAlarm(action));
            assertEquals(phrase, expected, ClockInput.requestedAlarm(rewrite(action)));
            assertNull(phrase, DeviceInput.parse(action));
        }
        var before = ZonedDateTime.parse("2026-12-29T06:30+07:00[Asia/Ho_Chi_Minh]");
        assertFalse(expected.canSet(before));
        assertTrue(expected.canSet(before.plusHours(1)));
        assertEquals(ClockInput.Missing.ALARM, ClockInput.missing(rewrite("Gọi tôi dậy nhé")));
        assertTrue(ClockInput.wakeUpRequest("Gọi tôi dậy lúc 65 giờ"));
        assertFalse(ClockInput.wakeUpRequest("Gọi Mai"));
    }

    @Test public void malformedWakeUpRequestsNeverBecomeContactLookups() {
        for (String phrase : new String[]{"Gọi tôi dậy lúc bây giờ", "Gọi mình dậy lúc 26 giờ",
                "goi tui day 7 gio hoac 9 gio", "Gọi tôi dậy lúc 7 giờ mỗi ngày",
                "Gọi anh dậy lúc 7 giờ rồi nhắn Nam"}) {
            String request = rewrite(phrase);
            assertFalse(phrase, Communication.handles(request));
            assertFalse(phrase, ClockInput.valid(request));
        }
        assertTrue(Communication.handles(rewrite("Gọi Mai")));
        assertTrue(Communication.handles(rewrite("Gọi cho mẹ")));
    }

    @Test public void minutesPeriodsAndDatesSurviveVietnameseWordOrder() {
        assertEquals(new ClockInput.Alarm(LocalTime.of(6, 30), ClockInput.Day.TOMORROW),
                ClockInput.requestedAlarm(rewrite("Ngày mai, nhớ gọi tôi dậy lúc sáu giờ rưỡi")));
        assertEquals(new ClockInput.Alarm(LocalTime.of(19, 15), ClockInput.Day.TODAY),
                ClockInput.requestedAlarm(rewrite("Tối hôm nay lúc bảy giờ mười lăm phút gọi tôi dậy nhé")));
        assertEquals(new ClockInput.Alarm(LocalTime.of(5, 45), ClockInput.Day.NEXT),
                ClockInput.requestedAlarm(rewrite("Gọi tôi dậy lúc 5h45")));
    }

    @Test public void noActionsFromQuestionsNegationDictationOrAmbiguousSpeech() {
        for (String phrase : new String[] {"Nhạc", "Nhạc nhỏ", "Tối quá", "Sáng quá", "Ồn quá",
                "Nhạc to quá?", "Nhạc lớn quá à", "Nhạc cao quá", "Tại sao nhạc lớn quá?", "Màn hình tối quá phải không?",
                "Màn hình không tối quá", "Nhạc hơi ổn", "Nhạc ổn quá", "Nhắc nhỏ quá",
                "Nhớ tiếng lại", "Đừng nhỏ tiếng xuống một chút", "Đừng giảm tiếng nhạc",
                "Nhạc lớn quá đừng giảm", "Màn hình tối quá nhưng đừng tăng",
                "Nhắn Mai là nhạc lớn quá", "Nhập màn hình tối quá", "Tìm nhạc lớn quá",
                "Nhạc lớn quá rồi gọi mẹ", "Nhỏ tiếng lên", "Nhỏ tiếng xuống 50%",
                "Màn hình tối quá 90%", "Tăng âm lượng lên không?", "Độ sáng không?",
                "Mai đừng gọi tôi dậy lúc 7 giờ", "Mai 7 giờ không gọi tôi dậy",
                "Mai 7 giờ đừng gọi tôi dậy", "Không gọi tôi dậy", "Không đánh thức mình",
                "Mai 7 giờ nhớ gọi Mai", "Nhắc tôi gọi mẹ lúc 7 giờ", "Nhắn Mai 7 giờ nhớ gọi tôi dậy",
                "Mai 7 giờ hoặc 8 giờ nhớ gọi tôi dậy", "Sáng mai 7 giờ tối nhớ gọi tôi dậy",
                "Gọi tôi dậy lúc bây giờ", "Đánh thức tôi không?", "Đặt báo thức 7 giờ không?",
                "Mai 25 giờ gọi tôi dậy", "Gọi tôi dậy lúc 7 giờ mỗi ngày",
                "Gọi tôi dậy lúc 7 giờ rồi mở YouTube", "Mai 7 giờ nhớ gọi tôi dậy và gọi mẹ",
                Normalizer.normalize("Mai bây giờ gọi tôi dậy", Normalizer.Form.NFD)}) {
            String result = rewrite(phrase);
            assertNull(phrase + " -> " + result, DeviceInput.parse(result));
            assertFalse(phrase + " -> " + result, ClockInput.valid(result));
        }
        assertEquals(new DeviceInput(VOLUME_SET, 0), DeviceInput.parse(rewrite("Đặt âm lượng không phần trăm")));
    }
}

package vn.jovi.assistant;

import java.time.LocalTime;
import org.junit.Test;

import static org.junit.Assert.*;
import static vn.jovi.assistant.DeviceInput.Kind.*;

/** Transcripts at the fresh-request boundary, never speech recordings or dictated replies. */
public class SpokenActionsTest {
    private static String normalize(String phrase) {
        return NaturalPhrases.rewrite(CommandSession.request(phrase));
    }

    @Test public void flashlightAndWirelessSettingsAreNeverAppLabels() {
        for (var phrase : new String[] {"Jovi ơi, bạn bật giúp mình đèn pin lên với nhé!",
                "Mở đèn pin giúp mình", "Bạn có thể mở hộ tớ đèn flash được không?",
                "bat gium tui den pin voi nha", "Mở cái đèn pin lên đi"}) {
            var result = normalize(phrase);
            assertFalse(phrase, CommandSession.simpleLaunch(result));
            assertEquals(phrase, new DeviceInput(TORCH_ON, -1), DeviceInput.parse(result));
        }
        assertEquals(TORCH_OFF, DeviceInput.parse(normalize("Tắt giùm em đèn pin đi ạ")).kind());
        assertEquals(WIFI_SETTINGS, DeviceInput.parse(normalize("Mở cài đặt Wi-Fi giúp anh với")).kind());
        assertEquals(BLUETOOTH_SETTINGS, DeviceInput.parse(normalize("Mở hộ mình Bluetooth nhé")).kind());
    }

    @Test public void keepOriginalAppLabelForAliasReview() {
        for (String[] example : new String[][] {
                {"Bạn có thể mở hộ mình YouTube lên được không?", "youtube"},
                {"Cho em vào ứng dụng Zalo với ạ", "zalo"},
                {"Jovi ơi mở giùm tui diu túp lên đi", "diu túp"},
                {"Mở TikTok lên giúp tôi với nhé", "tiktok"},
                {"Mở Camera A", "camera a"},
                {"Mở Máy tính nhỏ", "máy tính nhỏ"},
                {"Mình muốn mở ứng dụng Facebook", "facebook"}}) {
            String result = normalize(example[0]);
            assertTrue(example[0], CommandSession.simpleLaunch(result));
            assertEquals(example[0], example[1], AppCommands.label(result));
        }
    }

    @Test public void spokenTargetsAreDifferentFromRelativeChanges() {
        assertEquals(new DeviceInput(VOLUME_SET, 35),
                DeviceInput.parse(normalize("Chỉnh giúp mình âm lượng về ba mươi lăm phần trăm nhé")));
        assertEquals(new DeviceInput(BRIGHTNESS_SET, 74),
                DeviceInput.parse(normalize("Tăng độ sáng màn hình lên bảy mươi tư phần trăm giúp tôi")));
        assertEquals(new DeviceInput(VOLUME_SET, 21),
                DeviceInput.parse(normalize("Giảm âm lượng xuống hai mươi mốt phần trăm đi")));
        assertEquals(new DeviceInput(VOLUME_UP, -1),
                DeviceInput.parse(normalize("Bạn tăng âm lượng lên một chút giúp mình được không?")));
        assertEquals(new DeviceInput(VOLUME_DOWN, -1),
                DeviceInput.parse(normalize("Vặn nhỏ tiếng lại một tí giùm mình")));
        assertEquals(new DeviceInput(BRIGHTNESS_DOWN, -1),
                DeviceInput.parse(normalize("Hạ độ sáng màn hình xuống một chút đi")));
        for (String phrase : new String[] {"Tăng âm lượng thêm 30%", "Tăng âm lượng lên 50% rồi tắt đèn pin",
                "giảm độ sáng thêm 10%", "chỉnh âm lượng về ba mươi và năm phần trăm",
                "Tăng tiếng xuống một chút", "Giảm âm lượng lên một chút",
                "Tăng độ sáng xuống 20%", "Giảm độ sáng lên tám mươi lăm phần trăm"}) {
            assertNull(phrase, DeviceInput.parse(normalize(phrase)));
        }
    }

    @Test public void preserveAlarmDayAndDoNotLoseVietnameseDiacritics() {
        var expected = new ClockInput.Alarm(LocalTime.of(7, 30), ClockInput.Day.TOMORROW);
        for (String phrase : new String[] {"Đặt giúp mình báo thức lúc bảy giờ rưỡi sáng mai nhé",
                "Bạn có thể đặt báo thức cho tôi sáng mai lúc 7 giờ 30 được không?",
                "Jovi ơi, đánh thức mình lúc bảy giờ rưỡi sáng mai với"}) {
            assertEquals(phrase, expected, ClockInput.requestedAlarm(normalize(phrase)));
        }
        assertEquals(300, ClockInput.timerSeconds(normalize("Hẹn giờ giúp tôi năm phút đi")));
        assertEquals(90, ClockInput.timerSeconds(normalize("Đếm ngược cho em một phút ba mươi giây nhé")));
        for (String phrase : new String[] {"Đặt giúp mình báo thức bây giờ nhé",
                "Đừng đánh thức tôi lúc 7 giờ", "Đặt báo thức lúc 7 giờ hoặc 9 giờ",
                "Hẹn giờ cho tôi 5 phút rồi gọi mẹ", "Đánh thức tôi lúc 7 giờ mỗi ngày"}) {
            assertFalse(phrase, ClockInput.valid(normalize(phrase)));
        }
    }

    @Test public void noActionFromQuestionsCorrectionsNegationOrQuotedInstructions() {
        for (String phrase : new String[] {"Bạn đừng mở Zalo lên", "Tôi không muốn mở ứng dụng YouTube",
                "Bạn có thể không bật đèn pin được không?", "Mình nói nhầm, đừng bật đèn pin",
                "Nhắn Mai là mở YouTube giúp mình với", "Nhập bật đèn pin giúp tôi",
                "Bạn bật đèn pin rồi mở Zalo giúp mình", "Vì sao không bật đèn pin được?",
                "Bật hay tắt đèn pin?", "Tôi muốn biết cách đặt báo thức lúc 7 giờ",
                "Bạn có thể mở Zalo rồi gọi mẹ được không?", "Mình muốn mở MoMo"}) {
            String result = normalize(phrase);
            assertEquals(phrase, phrase, result);
            assertNull(phrase, DeviceInput.parse(result));
            assertFalse(phrase, CommandSession.simpleLaunch(result));
            assertFalse(phrase, ClockInput.valid(result));
        }
    }
}

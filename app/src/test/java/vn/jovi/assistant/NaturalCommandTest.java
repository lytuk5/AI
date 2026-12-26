package vn.jovi.assistant;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;

import static org.junit.Assert.*;

public class NaturalCommandTest {
    private static final ZonedDateTime BEFORE = ZonedDateTime.parse("2026-12-31T06:59:00+07:00");
    private static final ZonedDateTime AFTER = BEFORE.plusMinutes(2);

    @Test public void tomorrowIsPreservedAcrossFormsAndYearBoundary() {
        for (String phrase : new String[]{
                "Jovi Jovi, đặt báo thức lúc 7 giờ sáng mai!", "bao thuc luc bay gio sang ngay mai",
                "Hãy hẹn báo thức sáng mai lúc bảy giờ", "đặt báo thức ngày mai lúc 7h",
                "báo thức mai 07:00", "set alarm for 7 am tomorrow", "set an alarm tomorrow at 7 AM"}) {
            assertTrue(phrase, ClockInput.handles(phrase));
            assertTrue(phrase, ClockInput.valid(phrase));
            var alarm = ClockInput.requestedAlarm(phrase);
            assertEquals(phrase, LocalTime.of(7, 0), alarm.time());
            assertEquals(phrase, LocalDate.of(2027, 1, 1), alarm.date(BEFORE));
            assertFalse(phrase, alarm.canSet(BEFORE));
            assertFalse(phrase, alarm.canSet(BEFORE.plusMinutes(1)));
            assertTrue(phrase, alarm.canSet(AFTER));
            assertNull(phrase, ClockInput.alarm(phrase));
        }
    }

    @Test public void todayMustNeverSilentlyBecomeTomorrow() {
        var alarm = ClockInput.requestedAlarm("Báo thức lúc 7 giờ sáng hôm nay");
        assertEquals(BEFORE.toLocalDate(), alarm.date(BEFORE));
        assertTrue(alarm.canSet(BEFORE));
        assertFalse(alarm.canSet(BEFORE.plusSeconds(59)));
        assertFalse(alarm.canSet(AFTER));
        assertTrue(ClockInput.valid("đặt báo thức 7 giờ"));
        assertTrue(ClockInput.valid("hẹn giờ 2 phút 30 giây"));
        assertTrue(ClockInput.valid("please set an alarm at 8 pm"));
    }

    @Test public void rejectDSTGapOrOverlap() {
        var alarm = ClockInput.requestedAlarm("báo thức 2h30 ngày mai");
        assertFalse(alarm.canSet(ZonedDateTime.parse("2026-03-28T12:20:00+01:00[Europe/Berlin]")));
        assertFalse(alarm.canSet(ZonedDateTime.parse("2026-10-24T12:20:00+02:00[Europe/Berlin]")));
        assertFalse(alarm.canSet(ZonedDateTime.parse("2026-10-25T02:45:00+02:00[Europe/Berlin]")));
    }

    @Test public void alarmDaysCannotBeInferredFromConflictingOrPartialPhrases() {
        for (String phrase : new String[]{null, "", "đừng đặt báo thức sáng mai lúc 7 giờ",
                "báo thức sáng mai", "bao thuc 7 gio mai va 8 gio", "báo thức 7 giờ sáng mai rồi gọi An",
                "báo thức ngày mai lúc 7 giờ hôm nay", "hẹn giờ 30 phút ngày mai",
                "đặt báo thức 7 giờ thứ hai", "đặt báo thức 7 giờ mỗi ngày", "đặt báo thức 7 giờ ngày kia",
                "đặt báo thức bây giờ", "đặt báo thức 7 giờ 30 thứ hai", "hẹn giờ 24 giờ 1 giây", "báo thức 7:5 sáng mai"}) {
            assertFalse(phrase, ClockInput.valid(phrase));
        }
    }

    @Test public void onlyBatteryRequestsCanUseTheBatteryShortcut() {
        for (String phrase : new String[]{"Cho tôi biết pin còn bao nhiêu?", "cho toi biet pin con bao nhieu",
                "giúp mình xem phần trăm pin", "Điện thoại còn bao nhiêu pin?", "Máy của mình còn mấy phần trăm pin?",
                "Jovi, kiểm tra pin", "how much battery is left?"}) {
            assertTrue(phrase, DeviceInput.isBattery(phrase));
        }
        for (String phrase : new String[]{null, "", "tăng âm lượng", "Mở đèn pin", "Nhắn cho An là pin còn bao nhiêu",
                "cho tôi biết mã PIN", "tắt đèn pin", "xem pin rồi gọi cho An", "Nhập pin", "what is my PIN"}) {
            assertFalse(phrase, DeviceInput.isBattery(phrase));
        }
    }

    @Test public void explicitVolumeTargetIsNeverInterpretedAsADelta() {
        for (String phrase : new String[]{"Tăng âm lượng lên 50%", "tang am luong len 50 phan tram",
                "Hãy tăng âm lượng lên năm mươi phần trăm", "Giảm âm lượng xuống 50%", "giảm âm lượng còn 50%"}) {
            assertEquals(phrase, new DeviceInput(DeviceInput.Kind.VOLUME_SET, 50), DeviceInput.parse(phrase));
        }
        assertEquals(DeviceInput.Kind.INVALID_VOLUME, DeviceInput.parse("Tăng âm lượng lên 110%").kind());
        assertNull(DeviceInput.parse("tăng âm lượng thêm 50%"));
        assertNull(DeviceInput.parse("đừng tăng âm lượng lên 50%"));
        assertNull(DeviceInput.parse("tăng âm lượng lên 50% rồi gọi An"));
    }

    @Test public void swipeDirectionDescribesFingerMotion() {
        assertEquals(ScreenInput.Action.DOWN, ScreenInput.parse("vuốt lên").action());
        assertEquals(ScreenInput.Action.DOWN, ScreenInput.parse("vuot len").action());
        assertEquals(ScreenInput.Action.UP, ScreenInput.parse("Vuốt xuống").action());
        assertEquals(ScreenInput.Action.UP, ScreenInput.parse("vuot xuong").action());
        assertEquals(ScreenInput.Action.RIGHT, ScreenInput.parse("Vuốt sang trái").action());
        assertEquals(ScreenInput.Action.LEFT, ScreenInput.parse("swipe right").action());
        assertEquals(ScreenInput.Action.UP, ScreenInput.parse("Cuộn lên").action());
        assertNull(ScreenInput.parse("vuốt lên rồi bấm Gửi"));
        assertNull(ScreenInput.parse("đừng vuốt xuống"));
    }
}

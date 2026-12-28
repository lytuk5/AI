package vn.jovi.assistant;

import org.junit.Test;
import java.time.ZonedDateTime;
import java.text.Normalizer;
import static org.junit.Assert.*;

public class AlarmReviewTest {
    private final ZonedDateTime before = ZonedDateTime.parse("2026-12-28T06:59:40+07:00[Asia/Ho_Chi_Minh]");
    private final ClockInput.Alarm next = ClockInput.requestedAlarm("báo thức 7 giờ");

    @Test public void noSilentRolloverWhileConfirming() {
        assertTrue(next.canSet(before));
        assertTrue(next.sameRequest(before, before.plusSeconds(3)));
        assertFalse(next.sameRequest(before, before.plusSeconds(21)));
        assertFalse(next.sameRequest(before, before.plusSeconds(15)));
        assertFalse(next.canSet(before.plusSeconds(21)));
        assertTrue(next.canSet(before.plusMinutes(2)));
    }
    @Test public void refusesManualToAutomaticSwitch() {
        var tomorrow = ClockInput.requestedAlarm("báo thức 7 giờ sáng mai");
        assertFalse(tomorrow.sameRequest(before, before.plusMinutes(2)));
        assertFalse(next.sameRequest(before, before.withZoneSameInstant(java.time.ZoneId.of("Asia/Tokyo"))));
        assertFalse(next.sameRequest(before, before.plusDays(1)));
    }
    @Test public void nextOccurrenceIsUnambiguous() {
        var alarm = ClockInput.requestedAlarm("báo thức 02:30");
        assertFalse(alarm.canSet(ZonedDateTime.parse("2026-03-29T01:40:00+01:00[Europe/Berlin]")));
        assertFalse(alarm.canSet(ZonedDateTime.parse("2026-10-25T01:40:00+02:00[Europe/Berlin]")));
        assertFalse(alarm.canSet(ZonedDateTime.parse("2026-10-25T02:45:00+02:00[Europe/Berlin]")));
    }
    @Test public void decomposedVietnameseNowIsNotSeven() {
        String now = Normalizer.normalize("bây giờ", Normalizer.Form.NFD);
        assertNull(ClockInput.requestedAlarm("báo thức " + now));
        assertEquals(0, ClockInput.timerSeconds("hẹn giờ " + now));
        assertNotNull(ClockInput.requestedAlarm("báo thức bảy giờ"));
    }
}

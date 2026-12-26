package vn.jovi.assistant;
import static org.junit.Assert.*;
import org.junit.Test;

public class ClockFollowUpTest {
    @Test public void askOnlyForTheOmittedField() {
        for (String phrase : new String[]{"Đặt báo thức", "bao thuc luc", "Set an alarm"}) {
            var missing = ClockInput.missing(phrase);
            assertEquals(phrase, ClockInput.Missing.ALARM, missing);
            var alarm = ClockInput.requestedAlarm(missing.complete("7 giờ sáng mai"));
            assertEquals(ClockInput.Day.TOMORROW, alarm.day());
            assertEquals(7, alarm.time().getHour());
        }
        for (String phrase : new String[]{"Hẹn giờ", "Đếm ngược", "set a timer for"}) {
            var missing = ClockInput.missing(phrase);
            assertEquals(phrase, ClockInput.Missing.DURATION, missing);
            assertEquals(150, ClockInput.timerSeconds(missing.complete("2 phút 30 giây")));
        }
    }

    @Test public void neverReinterpretInvalidOrUnrelatedInput() {
        assertEquals(0, ClockInput.timerSeconds("Hẹn giờ bây giờ"));
        assertEquals(25200, ClockInput.timerSeconds("Hẹn giờ bảy giờ"));
        assertNull(ClockInput.missing("Báo thức sáng mai"));
        assertNull(ClockInput.missing("Hẹn giờ -7 phút"));
        for (String answer : new String[]{"Hủy", "Gọi Bình", "7 giờ rồi nhắn An", "Bây giờ", "Xác nhận"}) {
            for (var field : ClockInput.Missing.values()) assertNull(answer, field.complete(answer));
        }
    }
}

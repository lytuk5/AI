package vn.jovi.assistant;

import org.junit.Test;

import java.time.LocalTime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class ClockInputTest {
    @Test public void alarmsAcceptDigitsAndVietnameseWords() {
        for (var phrase : new String[]{"đặt báo thức lúc 7 giờ 30", "báo thức 07:30",
                "đặt báo thức 7h30", "hẹn báo thức lúc bảy giờ rưỡi sáng",
                "bao thuc bay gio ba muoi phut", "set an alarm for 7:30 am"}) {
            assertTrue(phrase, ClockInput.handles(phrase));
            assertEquals(phrase, LocalTime.of(7, 30), ClockInput.alarm(phrase));
        }
        assertEquals(LocalTime.of(21, 15), ClockInput.alarm("báo thức 9 giờ mười lăm phút tối"));
        assertEquals(LocalTime.of(14, 0), ClockInput.alarm("báo thức hai giờ chiều"));
        assertEquals(LocalTime.of(23, 59), ClockInput.alarm("đặt báo thức lúc 23:59"));
    }

    @Test public void distinguishesNoonAndMidnight() {
        assertEquals(LocalTime.NOON, ClockInput.alarm("báo thức 12 giờ trưa"));
        assertEquals(LocalTime.NOON, ClockInput.alarm("set alarm at 12 pm"));
        assertEquals(LocalTime.MIDNIGHT, ClockInput.alarm("báo thức 12 giờ đêm"));
        assertEquals(LocalTime.MIDNIGHT, ClockInput.alarm("set alarm at 12 am"));
        assertEquals(LocalTime.of(1, 0), ClockInput.alarm("báo thức 1 giờ đêm"));
    }

    @Test public void rejectsInvalidOrPartialAlarms() {
        for (var phrase : new String[]{"báo thức", "báo thức 24:00", "báo thức 12:60",
                "báo thức 7:5", "báo thức 19 giờ tối", "báo thức 7 giờ ngày mai",
                "báo thức 5 giờ hoặc 7 giờ", "đừng đặt báo thức 7 giờ", "báo thức 7.5"}) {
            assertNull(phrase, ClockInput.alarm(phrase));
        }
        assertFalse(ClockInput.handles("không hẹn giờ 30 phút"));
    }

    @Test public void timersAcceptMixedUnitsAndBoundaries() {
        assertEquals(1, ClockInput.timerSeconds("đếm ngược 1 giây"));
        assertEquals(300, ClockInput.timerSeconds("hẹn giờ năm phút"));
        assertEquals(1800, ClockInput.timerSeconds("hẹn giờ nửa tiếng"));
        assertEquals(5430, ClockInput.timerSeconds("hẹn giờ một tiếng ba mươi phút và 30 giây"));
        assertEquals(3630, ClockInput.timerSeconds("set a timer for 1 hour and 30 seconds"));
        assertEquals(86400, ClockInput.timerSeconds("hẹn giờ 24 giờ"));
        assertEquals(86400, ClockInput.timerSeconds("start timer 86400 seconds"));
    }

    @Test public void rejectsOutOfRangeAmbiguousAndPartialTimers() {
        for (var phrase : new String[]{"hẹn giờ", "hẹn giờ 0 giây", "hẹn giờ 86401 giây",
                "hẹn giờ 24 giờ 1 giây", "hẹn giờ 1 phút 1 phút", "hẹn giờ 2 giây 1 phút",
                "đếm ngược 5 phút và", "hẹn giờ 5 phút nữa", "hẹn giờ 10 phút hoặc 20 phút",
                "hẹn giờ 1.5 giờ", "hẹn giờ -1 phút", "đếm ngược 99999 giờ"}) {
            assertEquals(phrase, 0, ClockInput.timerSeconds(phrase));
        }
    }
}

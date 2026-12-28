package vn.jovi.assistant;

import java.time.ZonedDateTime;

import org.junit.Test;
import static org.junit.Assert.*;

public class ReminderCommandsTest {
    private static final ZonedDateTime NOW = ZonedDateTime.parse("2026-12-31T19:30:00+07:00[Asia/Ho_Chi_Minh]");

    @Test public void vietnameseDateRollover() {
        var draft = ReminderCommands.parse("Jovi Jovi, nhắc tao mang áo mưa lúc 7 giờ sáng mai nhé!", NOW);
        assertEquals("mang áo mưa", draft.title());
        assertEquals(NOW.plusDays(1).withHour(7).withMinute(0), draft.start());
    }

    @Test public void exactDateAndTitle() {
        var english = ReminderCommands.parse("Remind me to visit Lan at 8:15 PM today", NOW);
        assertEquals("visit Lan", english.title());
        assertEquals(NOW.withHour(20).withMinute(15), english.start());
        var spoken = ReminderCommands.parse("Nhắc mình gọi An lúc tám giờ rưỡi sáng mai", NOW);
        assertEquals("gọi An", spoken.title());
        assertEquals(NOW.plusDays(1).withHour(8), spoken.start());
        assertEquals(NOW.plusDays(1).withHour(6),
                ReminderCommands.parse("dat loi nhac di bo luc 6h30", NOW).start());
    }

    @Test public void rejectsUnclearSensitiveAndPastTimes() {
        assertFalse(ReminderCommands.handles("nhạc thư giãn"));
        assertTrue(ReminderCommands.handles("Nhắc tôi họp"));
        for (String input : new String[] {"Nhắc tôi họp", "Nhắc tôi lúc 7 giờ", "Nhắc tôi họp lúc 29h",
                "Nhắc tôi họp lúc 18h hôm nay", "Nhắc tôi họp lúc 7 giờ rồi gọi An",
                "Nhắc tôi OTP 123456 lúc 7h", "Remind me to check my password at 8pm",
                "nhắc tao đi học lúc bây giờ", "nhắc mình đi học ngày mai lúc 22h",
                "Đừng nhắc tôi họp lúc 7 giờ", "Remind me to call at 7am at 8am"}) {
            assertNull(input, ReminderCommands.parse(input, NOW));
        }
    }

    @Test public void rejectsClockChangeGapAndOverlap() {
        assertNull(ReminderCommands.parse("remind me to pack at 2:30 am tomorrow",
                ZonedDateTime.parse("2026-03-07T10:00:00-05:00[America/New_York]")));
        assertNull(ReminderCommands.parse("remind me to pack at 1:30 am tomorrow",
                ZonedDateTime.parse("2026-10-31T10:00:00-04:00[America/New_York]")));
    }
}

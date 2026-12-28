package vn.jovi.assistant;

import org.junit.Test;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.Instant;
import static org.junit.Assert.*;
import static vn.jovi.assistant.PlannerSchedule.Repeat.*;

public class PlannerScheduleTest {
    private final ZoneId utc = ZoneId.of("UTC");
    private final LocalDateTime start = LocalDateTime.parse("2024-01-31T09:30");

    @Test public void oneShotStopsAndDoesNotFireEarly() {
        var once = new PlannerSchedule(start, ONCE);
        assertNull(once.at(1));
        assertEquals(-1, once.latest(Instant.parse("2024-01-31T09:29:59Z"), utc));
        assertEquals(0, once.latest(Instant.parse("2024-01-31T09:30:00Z"), utc));
        assertFalse(once.occursOn(start.plusDays(1).toLocalDate()));
    }

    @Test public void monthlyRestoresAnchorAndHandlesLeapYear() {
        var monthly = new PlannerSchedule(start, MONTHLY);
        assertTrue(monthly.occursOn(LocalDate.parse("2024-02-29")));
        assertFalse(monthly.occursOn(LocalDate.parse("2024-03-29")));
        assertTrue(monthly.occursOn(LocalDate.parse("2024-03-31")));
        assertTrue(monthly.occursOn(LocalDate.parse("2025-02-28")));
        assertEquals(1, monthly.latest(Instant.parse("2024-03-30T09:30:00Z"), utc));
        assertEquals(13, monthly.latest(Instant.parse("2025-02-28T09:30:00Z"), utc));
    }

    @Test public void weeklyMissedOccurrencesAndZoneChange() {
        var weekly = new PlannerSchedule(start, WEEKLY);
        assertFalse(weekly.occursOn(LocalDate.parse("2024-01-24")));
        assertTrue(weekly.occursOn(LocalDate.parse("2024-02-14")));
        var now = Instant.parse("2024-02-14T02:30:00Z");
        assertEquals(1, weekly.latest(now, utc));
        assertEquals(2, weekly.latest(now, ZoneId.of("Asia/Ho_Chi_Minh")));
    }

    @Test public void daylightSavingDoesNotShiftFollowingDays() {
        var ny = ZoneId.of("America/New_York");
        var daily = new PlannerSchedule(LocalDateTime.parse("2024-03-09T02:30"), DAILY);
        assertEquals(0, daily.latest(Instant.parse("2024-03-10T07:29:00Z"), ny));
        assertEquals(1, daily.latest(Instant.parse("2024-03-10T07:30:00Z"), ny));
        assertEquals(2, daily.latest(Instant.parse("2024-03-11T06:30:00Z"), ny));
    }

    @Test public void weekdaysMatchCalendarAcrossAllAnchorsAndLongGaps() {
        for (int startOffset = 0; startOffset < 5; startOffset++) {
            var anchor = LocalDateTime.parse("2024-01-29T09:00").plusDays(startOffset);
            var schedule = new PlannerSchedule(anchor, WEEKDAYS);
            long expected = -1;
            for (int days = 0; days < 750; days++) {
                var date = anchor.plusDays(days);
                var now = date.atZone(utc).toInstant();
                boolean workday = date.getDayOfWeek().getValue() <= 5;
                assertEquals(workday, schedule.occursOn(date.toLocalDate()));
                assertEquals(expected, schedule.latest(now.minusSeconds(1), utc));
                if (workday) assertEquals(date, schedule.at(++expected));
                assertEquals(expected, schedule.latest(now, utc));
            }
        }
    }

    @Test public void weekdaysRejectWeekendAnchorRatherThanSilentlyMovingIt() {
        for (int days = 3; days < 5; days++) {
            var weekend = start.plusDays(days);
            assertThrows(IllegalArgumentException.class, () -> new PlannerSchedule(weekend, WEEKDAYS));
        }
    }

    @Test public void weekdaysKeepLocalTimeAcrossDstWeekend() {
        var schedule = new PlannerSchedule(LocalDateTime.parse("2024-03-08T09:00"), WEEKDAYS);
        var ny = ZoneId.of("America/New_York");
        assertEquals(0, schedule.latest(Instant.parse("2024-03-11T12:59:59Z"), ny));
        assertEquals(1, schedule.latest(Instant.parse("2024-03-11T13:00:00Z"), ny));
        assertEquals(LocalDateTime.parse("2024-03-11T09:00"), schedule.at(1));
    }
}

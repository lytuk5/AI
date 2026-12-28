package vn.jovi.assistant;

import org.junit.Test;
import java.time.ZonedDateTime;
import static org.junit.Assert.*;

public class BedtimePlanTest {
    private final ZonedDateTime night = ZonedDateTime.parse("2026-12-27T22:00:00+07:00");
    private final BedtimePlan preset = BedtimePlan.DEFAULT;

    @Test public void opensOnlyForStandaloneRequests() {
        assertTrue(RoutineCommands.handles("Jovi Jovi, tao chuẩn bị đi ngủ."));
        assertTrue(RoutineCommands.handles("Chế độ ngủ"));
        assertTrue(RoutineCommands.handles("I'm going to bed"));
        assertFalse(RoutineCommands.handles("Đừng bật chế độ ngủ"));
        assertFalse(RoutineCommands.handles("Nhắn Mai là tao chuẩn bị đi ngủ"));
        assertFalse(RoutineCommands.handles("Bedtime and call Sam"));
        assertFalse(RoutineCommands.handles(null));
    }

    @Test public void onlySelectedActionsAreGenerated() {
        BedtimePlan silent = new BedtimePlan(true, 0, false, 0);
        assertNull(silent.alarmCommand(night));
        assertEquals(new DeviceInput(DeviceInput.Kind.VOLUME_SET, 0), DeviceInput.parse(silent.volumeCommand()));
        assertNull(new BedtimePlan(false, 10, true, 60).volumeCommand());
        assertFalse(new BedtimePlan(false, 10, false, 60).stillValid(night, night, 1));
    }

    @Test public void nextDateRoundTripsThroughClockGrammar() {
        for (int minute = 0; minute < 1440; minute++) {
            BedtimePlan plan = new BedtimePlan(false, 0, true, minute);
            assertEquals(plan.alarm(night), ClockInput.requestedAlarm(plan.alarmCommand(night)));
        }
        assertEquals(ClockInput.Day.TOMORROW, preset.alarm(night).day());
        assertEquals(ClockInput.Day.TODAY, preset.alarm(night.plusHours(3)).day());
    }

    @Test public void staleOrAmbiguousHandoffIsRejected() {
        assertTrue(preset.stillValid(night, night.plusSeconds(44), 44000));
        assertFalse(preset.stillValid(night, night.plusSeconds(45), 45000));
        var midnight = night.plusHours(2);
        assertFalse(preset.stillValid(midnight.minusSeconds(2), midnight, 2000));
        var soon = midnight.plusHours(6).plusMinutes(29).plusSeconds(56);
        assertFalse(preset.stillValid(soon, soon, 0));
        var spring = ZonedDateTime.parse("2026-03-08T00:30:00-05:00[America/New_York]");
        assertFalse(new BedtimePlan(true, 20, true, 150).stillValid(spring, spring, 1));
    }

    @Test public void malformedSavedRoutineCannotCrashTheEditor() {
        assertEquals(preset, BedtimePlan.restore(java.util.Map.of("minutes", "oops")));
        assertEquals(preset, BedtimePlan.restore(java.util.Map.of(
                "minutes", 1440, "percent", 50, "volume", false, "alarm", true)));
        assertEquals(new BedtimePlan(true, 0, true, 1439), BedtimePlan.restore(java.util.Map.of(
                "minutes", 1439, "percent", 0, "volume", true, "alarm", true)));
    }
}

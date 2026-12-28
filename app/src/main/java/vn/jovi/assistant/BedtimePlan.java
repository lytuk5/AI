package vn.jovi.assistant;

import java.time.LocalTime;
import java.time.ZonedDateTime;

/** Only user-selected typed values can become commands. No dictation or saved command text. */
record BedtimePlan(boolean setVolume, int percent, boolean setAlarm, int minutes) {
    static final BedtimePlan DEFAULT = new BedtimePlan(true, 20, true, 390);

    static BedtimePlan restore(java.util.Map<String, ?> preferences) {
        if (preferences.get("volume") instanceof Boolean volume
                && preferences.get("percent") instanceof Integer percent
                && preferences.get("alarm") instanceof Boolean alarm
                && preferences.get("minutes") instanceof Integer minutes
                && percent >= 0 && percent <= 100 && minutes >= 0 && minutes < 1440)
            return new BedtimePlan(volume, percent, alarm, minutes);
        return DEFAULT;
    }

    BedtimePlan {
        if (percent < 0 || percent > 100 || minutes < 0 || minutes >= 1440)
            throw new IllegalArgumentException("Invalid bedtime settings");
    }

    boolean empty() { return !setVolume && !setAlarm; }

    String volumeCommand() { return setVolume ? "volume " + percent + "%" : null; }

    LocalTime time() { return LocalTime.of(minutes / 60, minutes % 60); }

    // Avoid NEXT: the date the user reviewed must survive a handoff across midnight.
    ClockInput.Alarm alarm(ZonedDateTime now) {
        if (!setAlarm) return null;
        return new ClockInput.Alarm(time(), time().isAfter(now.toLocalTime())
                ? ClockInput.Day.TODAY : ClockInput.Day.TOMORROW);
    }

    String alarmCommand(ZonedDateTime now) {
        if (!setAlarm) return null;
        return "set alarm " + time() + (alarm(now).day() == ClockInput.Day.TODAY ? " today" : " tomorrow");
    }

    boolean stillValid(ZonedDateTime reviewed, ZonedDateTime now, long elapsedMillis) {
        if (empty() || elapsedMillis < 0 || elapsedMillis >= 45_000) return false;
        if (!setAlarm) return true;
        return reviewed.getZone().equals(now.getZone())
                && reviewed.toLocalDate().equals(now.toLocalDate())
                && alarm(reviewed).equals(alarm(now))
                && alarm(reviewed).canSet(reviewed) && alarm(now).canSet(now);
    }
}


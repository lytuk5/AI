package vn.jovi.assistant;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** Repeat relative to the original local date, including after a short month or a DST gap. */
final class PlannerSchedule {
    enum Repeat { ONCE, DAILY, WEEKLY, MONTHLY }

    final LocalDateTime start;
    final Repeat repeat;

    PlannerSchedule(LocalDateTime start, Repeat repeat) {
        this.start = start;
        this.repeat = repeat;
    }

    LocalDateTime at(long index) {
        if (index < 0) return null;
        return switch (repeat) {
            case ONCE -> index == 0 ? start : null;
            case DAILY -> start.plusDays(index);
            case WEEKLY -> start.plusWeeks(index);
            case MONTHLY -> start.plusMonths(index);
        };
    }

    private long approximateIndex(LocalDate day) {
        LocalDate first = start.toLocalDate();
        if (day.isBefore(first)) return -1;
        return switch (repeat) {
            case ONCE -> 0;
            case DAILY -> ChronoUnit.DAYS.between(first, day);
            case WEEKLY -> ChronoUnit.WEEKS.between(first, day);
            case MONTHLY -> ChronoUnit.MONTHS.between(first.withDayOfMonth(1), day.withDayOfMonth(1));
        };
    }

    boolean occursOn(LocalDate day) {
        LocalDateTime occurrence = at(approximateIndex(day));
        return occurrence != null && day.equals(occurrence.toLocalDate());
    }

    // Coalesce missed alerts after downtime. Never iterate over the entire missed period.
    long latest(java.time.Instant now, ZoneId zone) {
        long i = approximateIndex(now.atZone(zone).toLocalDate());
        if (i >= 0 && at(i).atZone(zone).toInstant().isAfter(now)) i--;
        return i;
    }
}

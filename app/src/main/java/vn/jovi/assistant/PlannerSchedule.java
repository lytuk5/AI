package vn.jovi.assistant;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/** Repeat relative to the original local date, including after a short month or a DST gap. */
final class PlannerSchedule {
    enum Repeat { ONCE, DAILY, WEEKLY, MONTHLY, WEEKDAYS }

    final LocalDateTime start;
    final Repeat repeat;

    PlannerSchedule(LocalDateTime start, Repeat repeat) {
        if (repeat == Repeat.WEEKDAYS && start.getDayOfWeek().getValue() > 5)
            throw new IllegalArgumentException("A weekday reminder must begin Monday through Friday");
        this.start = start;
        this.repeat = repeat;
    }

    LocalDateTime at(long index) {
        if (index < 0) return null;
        return switch (repeat) {
            case ONCE -> index == 0 ? start : null;
            case DAILY -> start.plusDays(index);
            case WEEKDAYS -> {
                long weekends = (start.getDayOfWeek().getValue() - 1L + index) / 5;
                yield start.plusDays(index + 2 * weekends);
            }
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
            case WEEKDAYS -> {
                // Settle missed weekend checks on Friday without walking every day.
                int offset = first.getDayOfWeek().getValue() - 1;
                long calendar = ChronoUnit.DAYS.between(first, day) + offset;
                yield calendar / 7 * 5 + Math.min(calendar % 7, 4) - offset;
            }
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

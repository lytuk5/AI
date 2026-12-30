package vn.jovi.assistant;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import vn.jovi.assistant.PlannerStore.Item;

/** In-process only. Neither the reminder text nor an editable row ID goes in a launch intent. */
record PlannerReminder(String token, ReminderCommands.Draft draft, Recent previous, long issuedAt) {
    private static final long WINDOW = 45_000L;
    private static Recent recent;
    private static PlannerReminder pending;
    private static long generation;

    record Recent(String id, ZonedDateTime start, LocalDate savedOn, long savedAt, long generation) {}

    // Called only after the atomic write succeeded, on PlannerStore.IO. Never infer “last”
    // from row order, search, a notification tap, or a reminder delivered while Jovi was away.
    static synchronized void saved(Item item, ZonedDateTime now, long elapsed) {
        generation++;
        recent = null;
        if (item == null || !eligible(item, now)) return;
        recent = new Recent(item.id, item.schedule.start.atZone(now.getZone()), now.toLocalDate(), elapsed, generation);
    }

    private static boolean eligible(Item item, ZonedDateTime now) {
        return !item.done && item.remind && item.delivered < 0 && item.schedule.repeat == PlannerSchedule.Repeat.ONCE
                && item.schedule.start.isAfter(now.toLocalDateTime())
                && now.getZone().getRules().getValidOffsets(item.schedule.start).size() == 1;
    }

    private static boolean fresh(long issuedAt, long elapsed) {
        return elapsed >= issuedAt && elapsed - issuedAt < WINDOW;
    }

    static synchronized Recent takeRecent(ZonedDateTime now, long elapsed) {
        Recent last = recent;
        recent = null;
        return last != null && fresh(last.savedAt, elapsed) && last.savedOn.equals(now.toLocalDate())
                && last.start.getZone().equals(now.getZone()) && last.start.isAfter(now) ? last : null;
    }

    static synchronized String offer(ReminderCommands.Draft draft, Recent previous, long elapsed) {
        String token = UUID.randomUUID().toString();
        pending = new PlannerReminder(token, draft, previous, elapsed);
        return token;
    }

    static synchronized PlannerReminder take(String token, long elapsed) {
        if (pending == null || !pending.token.equals(token)) return null;
        PlannerReminder result = pending;
        pending = null;
        return fresh(result.issuedAt, elapsed) ? result : null;
    }

    // Recheck after the async encrypted read. An expired or stale edit can never become an insert.
    Item proposed(List<Item> rows, ZonedDateTime now, long elapsed) {
        if (!fresh(issuedAt, elapsed) || !draft.start().getZone().equals(now.getZone())
                || !draft.start().isAfter(now)) return null;
        String title = draft.title();
        String id = UUID.randomUUID().toString();
        if (previous != null) {
            if (!unchanged(previous) || !previous.start().isAfter(now)) return null;
            Item original = original(rows);
            if (original == null || !eligible(original, now)
                    || !original.schedule.start.equals(previous.start().toLocalDateTime())) return null;
            id = original.id;
            title = original.body;
        }
        return new Item(id, title, new PlannerSchedule(draft.start().toLocalDateTime(),
                PlannerSchedule.Repeat.ONCE), false, true, -1);
    }

    private static synchronized boolean unchanged(Recent value) {
        return value.generation == generation;
    }

    Item original(List<Item> rows) {
        if (previous == null) return null;
        for (Item row : rows) if (row.id.equals(previous.id)) return row;
        return null;
    }
}

package vn.jovi.assistant;

import org.junit.After;
import org.junit.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import vn.jovi.assistant.PlannerStore.Item;
import vn.jovi.assistant.ReminderCommands.Draft;

import static org.junit.Assert.*;
import static vn.jovi.assistant.PlannerSchedule.Repeat.*;

public class ReminderReviewTest {
    private static final ZonedDateTime NOW = ZonedDateTime.parse("2026-12-31T16:30:00+07:00[Asia/Ho_Chi_Minh]");
    private static final ZonedDateTime TOMORROW = NOW.plusDays(1).withHour(7).withMinute(0);
    private static final String FIRST = "Nhắc anh nộp bài lúc 7 giờ";
    private static final String CORRECTION = "À đổi thành 8 giờ tối mai nhé";
    private final List<Draft> shown = new ArrayList<>(), opened = new ArrayList<>();
    private final AtomicReference<ZonedDateTime> clock = new AtomicReference<>(NOW);

    private CommandSession.Confirmation request() {
        var gate = new CommandSession.Confirmation();
        var draft = ReminderCommands.parse(FIRST, NOW);
        gate.requestReminder(FIRST, 100, new ReminderCommands.Review(draft, NOW, clock::get, shown::add, opened::add));
        return gate;
    }

    @After public void resetRecent() {
        PlannerReminder.saved(null, NOW, 0);
    }

    @Test public void dialogueEditsOnlyTimeRequiresAnotherConfirmationAndOpensOnce() {
        var gate = request();
        assertTrue(gate.editingReminder());
        assertTrue(gate.reviseReminder(CORRECTION, 105));
        assertEquals(List.of(new Draft("nộp bài", TOMORROW.withHour(20))), shown);
        assertTrue(gate.pending());
        assertTrue(opened.isEmpty());
        assertFalse(gate.reviseReminder("xác nhận", 110));
        assertTrue(gate.consume("xác nhận", 110));
        assertEquals(shown, opened);
        assertFalse(gate.consume("xác nhận", 111));
        assertFalse(gate.editingReminder());
    }

    @Test public void correctionCannotExtendDeadlineOrAffectAnotherCommand() {
        var gate = request();
        assertFalse(gate.reviseReminder(CORRECTION, 99));
        assertTrue(gate.reviseReminder(CORRECTION, 45_099));
        assertFalse(gate.reviseReminder("9 giờ", 45_100));
        assertFalse(gate.consume("confirm", 45_100));
        assertTrue(opened.isEmpty());
        gate = request();
        gate.request("an unrelated command", 200, ignored -> fail());
        assertFalse(gate.editingReminder());
        assertFalse(gate.reviseReminder(CORRECTION, 210));
        assertFalse(gate.consume(CORRECTION, 210));
    }

    @Test public void titleAndDateArePinnedForTimeOnlyCorrections() {
        var gate = request();
        assertTrue(gate.reviseReminder("à, đổi thành 9 giờ sáng nhé!", 111));
        assertTrue(gate.reviseReminder("tám giờ rưỡi tối", 114));
        assertEquals(TOMORROW.withHour(9), shown.get(0).start());
        assertEquals(TOMORROW.withHour(20).withMinute(30), shown.get(1).start());
        assertTrue(gate.consume("confirm", 120));
        assertEquals(List.of(shown.get(1)), opened);
        var today = new Draft("Họp", NOW.plusHours(1));
        assertNull(ReminderCommands.corrected(today, "đổi thành 7 giờ", NOW, true));
    }

    @Test public void explicitLocalSuffixIsNeverPartOfTitleOrTime() {
        for (String text : List.of("Nhắc anh Nộp bài lúc 7 giờ trong Jovi nhé",
                "Nhắc cho chị Nộp bài lúc bảy giờ sáng mai trong Sổ tay",
                "Nhắc em Nộp bài lúc 7h", "Nhắc giúp anh Nộp bài lúc 7 giờ", "Nhac tui Nộp bài luc 7 gio ngay mai trong Jovi",
                "Remind me to Nộp bài at 7 am tomorrow in Jovi please")) {
            assertTrue(text, ReminderCommands.handles(text));
            assertEquals(text, new Draft("Nộp bài", TOMORROW), ReminderCommands.parse(text, NOW));
        }
    }

    @Test public void correctionsSurviveFreshCommandNormalizationAndDoNotTriggerSequences() {
        for (String text : List.of(FIRST, FIRST + " trong Jovi", CORRECTION,
                "À, đổi thành 8 giờ tối mai nhé", "Dời lời nhắc vừa lưu sang 20:00 ngày mai",
                "doi thanh 8 gio toi mai", "Change it to 8 pm tomorrow")) {
            String command = CommandSession.request(text);
            assertNull(text, WorkspaceRequest.parse(command));
            assertNull(text, CommandSequence.parse(command));
            String normalized = new ShortDialogue().resolve(NaturalPhrases.rewrite(command), 0);
            assertTrue(text, ReminderCommands.handles(normalized));
            if (!text.startsWith(FIRST))
                assertEquals(text, TOMORROW.withHour(20),
                        ReminderCommands.corrected(new Draft("test", TOMORROW), normalized, NOW, false).start());
        }
    }

    @Test public void onlyPendingReviewAcceptsBareTime() {
        var first = new Draft("bài", TOMORROW);
        assertNotNull(ReminderCommands.corrected(first, "9 giờ sáng mai", NOW, true));
        assertNull(ReminderCommands.corrected(first, "9 giờ sáng mai", NOW, false));
        for (String text : List.of("8 giờ", "Nhạc anh thích", "Đổi thành 8 kg", "Đổi thành 8",
                "Đổi sang kilôgam", "Chuyển sang tiếng Việt", "Đổi giờ sang 8",
                "Đừng đổi thành 8 giờ", "Ghi chú đổi thành 8 giờ", "Mở Jovi lúc 8 giờ"))
            assertFalse(text, ReminderCommands.handles(text));
    }

    @Test public void refuseAmbiguousSensitiveOrChainedReplies() {
        for (String text : List.of("Đổi thành 8 giờ?", "đổi thành 8 giờ？", "8 giờ hay 9 giờ", "8 giờ, 9 giờ",
                "8 giờ tối hôm nay rồi gọi An", "8 giờ tối mai xác nhận", "đổi thành 17 giờ hôm nay được không",
                "đổi thành 14 giờ hôm nay", "đổi thành bây giờ", "đổi thành 30h", "đổi thành 8:90",
                "8 giờ OTP 123456", "mật khẩu 8 giờ", "đổi thành 8\u200D giờ", "đổi thành 8\ngiờ",
                "đừng đổi thành 8 giờ", "nhắc tôi gọi mẹ lúc 8 giờ", "hủy", "đổi thành 8 giờ " + "a".repeat(500))) {
            var gate = request();
            assertFalse(text, gate.reviseReminder(text, 150));
            assertFalse(text, gate.consume(text, 150));
            assertFalse(gate.pending());
        }
        assertTrue(shown.isEmpty());
        assertTrue(opened.isEmpty());
        assertNull(ReminderCommands.parse(FIRST + "?", NOW));
    }

    @Test public void rejectDayAndZoneChangesBeforeOpeningEditor() {
        for (var changed : List.of(NOW.plusDays(1).withHour(1), NOW.withZoneSameInstant(ZoneId.of("UTC")))) {
            var gate = request();
            clock.set(changed);
            assertFalse(gate.reviseReminder(CORRECTION, 120));
            assertTrue(gate.consume("confirm", 125));
            assertNull(opened.remove(0));
        }
    }

    @Test public void rejectMissingOrRepeatedLocalTimes() {
        for (String time : List.of("2026-03-07T10:00:00-05:00[America/New_York]",
                "2026-10-31T10:00:00-04:00[America/New_York]")) {
            var now = ZonedDateTime.parse(time);
            var draft = new Draft("test", now.plusDays(1));
            String change = time.contains("03-07") ? "change to 2:30 am tomorrow" : "change to 1:30 am tomorrow";
            assertNull(ReminderCommands.corrected(draft, change, now, true));
        }
    }

    private static Item item(String id) {
        return new Item(id, "nộp bài", new PlannerSchedule(TOMORROW.toLocalDateTime(), ONCE), false, true, -1);
    }

    private static PlannerReminder edit(Item old) {
        PlannerReminder.saved(old, NOW, 5);
        var last = PlannerReminder.takeRecent(NOW, 10);
        assertNotNull(last);
        Draft draft = ReminderCommands.corrected(new Draft("", last.start()), CORRECTION, NOW, false);
        String token = PlannerReminder.offer(draft, last, 20);
        return PlannerReminder.take(token, 25);
    }

    @Test public void correctMostRecentlySavedRowByIdWithoutDuplicatingItsTwin() {
        Item old = item("selected"), other = item("same title and time");
        List<Item> rows = new ArrayList<>(List.of(old, other));
        PlannerReminder change = edit(old);
        assertSame(old, change.original(rows));
        Item proposed = change.proposed(rows, NOW, 30);
        assertEquals(old.id, proposed.id);
        assertEquals(old.body, proposed.body);
        assertEquals(TOMORROW.withHour(20).toLocalDateTime(), proposed.schedule.start);
        assertEquals(2, rows.size());
        assertSame(old, rows.get(0)); // review doesn't save
        assertTrue(PlannerStore.replace(rows, old, proposed));
        assertFalse(PlannerStore.replace(rows, old, proposed));
        assertFalse(PlannerStore.replace(rows, null, proposed));
        assertEquals(List.of(proposed, other), rows);
    }

    @Test public void onlyOneFreshOneShotDraftCanReachPlanner() {
        String token = PlannerReminder.offer(new Draft("title", TOMORROW), null, 50);
        assertNull(PlannerReminder.take("wrong", 51));
        PlannerReminder create = PlannerReminder.take(token, 52);
        assertNull(PlannerReminder.take(token, 53));
        var proposed = create.proposed(List.of(), NOW, 54);
        assertNull(create.original(List.of()));
        assertEquals("title", proposed.body);
        assertTrue(proposed.remind);
        assertFalse(proposed.done);
        assertEquals(-1, proposed.delivered);
        assertEquals(ONCE, proposed.schedule.repeat);
        assertEquals(TOMORROW.toLocalDateTime(), proposed.schedule.start);
        assertNull(create.proposed(List.of(), NOW, 45_050));
        String expired = PlannerReminder.offer(new Draft("expired", TOMORROW), null, 50);
        assertNull(PlannerReminder.take(expired, 45_050));
    }

    @Test public void cannotEditExpiredOrIneligibleReminders() {
        var old = item("id");
        for (long elapsed : new long[]{99, 45_100, Long.MAX_VALUE}) {
            PlannerReminder.saved(old, NOW, 100);
            assertNull(PlannerReminder.takeRecent(NOW, elapsed));
        }
        PlannerReminder.saved(old, NOW, 100);
        assertNotNull(PlannerReminder.takeRecent(NOW, 45_099));
        assertNull(PlannerReminder.takeRecent(NOW, 45_099));
        PlannerReminder.saved(old, NOW, 100);
        assertNull(PlannerReminder.takeRecent(NOW.withZoneSameInstant(ZoneId.of("UTC")), 101));
        for (var invalid : List.of(new Item("id", "test", old.schedule, true, true, -1),
                new Item("id", "test", old.schedule, false, false, -1),
                new Item("id", "test", old.schedule, false, true, 0),
                new Item("id", "test", new PlannerSchedule(old.schedule.start, DAILY), false, true, -1),
                new Item("id", "test", new PlannerSchedule(NOW.toLocalDateTime(), ONCE), false, true, -1))) {
            PlannerReminder.saved(invalid, NOW, 100);
            assertNull(PlannerReminder.takeRecent(NOW, 101));
        }
    }

    @Test public void deletionDeliveryAndConcurrentChangesDoNotFallBackToInsert() {
        Item old = item("id");
        PlannerReminder change = edit(old);
        assertNull(change.proposed(List.of(), NOW, 40));
        assertNull(change.proposed(List.of(item("other")), NOW, 40));
        Item delivered = item("id");
        delivered.delivered = 0;
        assertNull(change.proposed(List.of(delivered), NOW, 40));
        assertNull(change.proposed(List.of(old), NOW.withZoneSameInstant(ZoneId.of("UTC")), 40));
        assertNull(change.proposed(List.of(old), TOMORROW, 40));
        var proposed = change.proposed(List.of(old), NOW, 40);
        Item concurrent = new Item("id", "changed", old.schedule, false, true, -1);
        PlannerReminder.saved(concurrent, NOW, 50);
        assertNull(change.proposed(List.of(concurrent), NOW, 51));
        var rows = new ArrayList<>(List.of(concurrent));
        assertFalse(PlannerStore.replace(rows, old, proposed));
        assertEquals(List.of(concurrent), rows);
        assertTrue(PlannerStore.replace(rows, concurrent, null));
        assertFalse(PlannerStore.replace(rows, old, proposed));
        assertTrue(rows.isEmpty());
    }

    @Test public void unchangedScheduleKeepsLatestDeliveryAndRejectsMismatchedKeys() {
        Item original = item("id"), latest = item("id");
        latest.delivered = 0;
        var rows = new ArrayList<>(List.of(latest));
        assertFalse(PlannerStore.replace(rows, original, item("another")));
        Item updated = new Item("id", "new title", latest.schedule, false, true, -1);
        assertTrue(PlannerStore.replace(rows, original, updated));
        assertEquals(0, updated.delivered);
        assertEquals(List.of(updated), rows);
    }
}

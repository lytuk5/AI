package vn.jovi.assistant;

import org.junit.Test;

import java.util.List;

import vn.jovi.assistant.MessageNotifications.Turn;
import static org.junit.Assert.*;
import static vn.jovi.assistant.MessageNotifications.formatThread;

public class NotificationSummaryTest {
    private final Turn first = new Turn(1, "Lan", "Mai họp lúc 9 giờ.");
    private final Turn next = new Turn(2, "An", "Mình sẽ gửi\nbáo cáo.");

    @Test public void speakerLinesAreChronologicalAndStableForTies() {
        var thread = formatThread("a", "Chat", "Đồ án", List.of(next, first, new Turn(2, "Mai", "Đã rõ.")));
        assertEquals("Chat · Đồ án", thread.label());
        assertEquals("Lan: Mai họp lúc 9 giờ.\nAn: Mình sẽ gửi báo cáo.\nMai: Đã rõ.", thread.text());
        assertFalse(thread.toString().contains("Lan"));
    }

    @Test public void singlePreviewWorksWithoutInventingSender() {
        var thread = formatThread("a", "SMS", null, List.of(new Turn(0, null, "Hẹn chiều mai")));
        assertEquals("SMS", thread.label());
        assertEquals("Hẹn chiều mai", thread.text());
    }

    @Test public void keyAndTextBothMatterWhenRecheckingSelection() {
        var original = formatThread("a", "SMS", "Lan", List.of(first));
        assertNotEquals(original, formatThread("b", "SMS", "Lan", List.of(first)));
        assertNotEquals(original, formatThread("a", "SMS", "Lan", List.of(first, next)));
    }

    @Test public void protectedOlderMessageOrSenderBlocksThread() {
        for (String value : List.of("Mã xác nhận", "O\u200bTP", "Vietcombank", "123456", "password")) {
            assertNull(formatThread("a", "SMS", "Lan", List.of(new Turn(0, "An", value), first)));
            assertNull(formatThread("a", "SMS", "Lan", List.of(new Turn(0, value, "Nhớ nhé"), first)));
            assertNull(formatThread("a", "SMS", value, List.of(first)));
        }
    }

    @Test public void skipMalformedAndOversizedThreads() {
        assertNull(formatThread("a", "SMS", "Lan", List.of()));
        assertNull(formatThread("a", "SMS", "Lan", List.of(new Turn(0, null, " \n "))));
        assertNull(formatThread("a", "SMS", "Lan", List.of(new Turn(0, "An", "a".repeat(3001)))));
        assertNull(formatThread("a", "SMS", "Lan", java.util.Collections.nCopies(26, first)));
        assertNull(formatThread("a", "SMS", "Lan",
                java.util.Collections.nCopies(25, new Turn(0, "An", "x".repeat(2500)))));
    }
}

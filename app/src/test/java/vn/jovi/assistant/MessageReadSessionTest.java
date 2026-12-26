package vn.jovi.assistant;

import org.junit.Test;

import vn.jovi.assistant.MessageNotifications.Endpoint;
import vn.jovi.assistant.MessageNotifications.Read;

import static org.junit.Assert.*;

public class MessageReadSessionTest {
    private final MessageReadSession session = new MessageReadSession();
    private int interruptions;

    private static Read sample() {
        // Unit tests use no Android binder. A non-null endpoint represents one validated reply action.
        return new Read("chat-1", "example.chat", 55, "Chat", "An", "Chat. An. Hẹn mai",
                new Endpoint(null, "result"));
    }

    private void begin(Read read) { session.begin(read, () -> interruptions++); }

    @Test public void fetchingAPreviewDoesNotEnableReply() {
        var read = sample();
        begin(read);
        assertSame(read, session.selected());
        assertNull(session.target(150));
        assertFalse(session.complete(null, 151));
        assertNull(session.target(152));
        assertTrue(session.complete(read, 180));
        assertEquals("An", session.target(181).conversation());
        session.clear();
        assertEquals(0, interruptions);
    }

    @Test public void failedOrStoppedReadRejectsALateCompletionAndStopsOnce() {
        var read = sample();
        begin(read);
        session.clear();
        session.clear();
        assertEquals(1, interruptions);
        assertNull(session.selected());
        assertFalse(session.complete(read, 200));
        assertNull(session.target(201));
    }

    @Test public void evenAnIdenticalNewRequestRequiresItsOwnCompletion() {
        var first = sample();
        var second = sample();
        assertEquals(first, second);
        begin(first);
        begin(second);
        assertEquals(1, interruptions);
        assertFalse(session.complete(first, 120));
        assertNull(session.target(121));
        assertTrue(session.complete(second, 130));
        var prior = session.target(145);
        assertFalse(session.complete(second, 155));
        assertSame(prior, session.target(156));
        var third = sample();
        begin(third);
        assertNull(session.target(157));
        assertTrue(session.complete(third, 158));
        assertNotSame(prior, session.target(159));
    }

    @Test public void removingChangingOrLockingRevokesCompletedReads() {
        var read = sample();
        begin(read);
        assertTrue(session.complete(read, 10));
        assertNotNull(session.target(11));
        session.clear();
        assertNull(session.target(12));
        assertNull(session.selected());
        assertFalse(session.complete(read, 13));
    }

    @Test public void replyWindowStartsAtCompletionAndNeverReopens() {
        var read = sample();
        begin(read);
        assertNull(session.target(1));
        assertTrue(session.complete(read, 60_000));
        assertNotNull(session.target(179_999));
        assertNull(session.target(180_000));
        assertNull(session.target(179_999));
        assertNull(session.selected());
        var next = sample();
        begin(next);
        assertTrue(session.complete(next, 300));
        assertNull(session.target(299));
        assertNull(session.target(301));
    }

    @Test public void aReadWithoutAFreeFormReplyActionCannotReuseThePreviousTarget() {
        var original = sample();
        begin(original);
        assertTrue(session.complete(original, 10));
        var noAction = new Read("new", "app", 60, "App", "Bình", "App. Bình. Hi", null);
        begin(noAction);
        assertTrue(session.complete(noAction, 11));
        assertNull(session.target(12));
        assertNull(session.selected());
    }

    @Test public void changedBodyOrActionIsNotTheSameSnapshot() {
        var original = sample();
        assertNotEquals(original, new Read(original.key(), original.packageName(), original.posted(),
                original.app(), original.conversation(), "Tin khác", original.endpoint()));
        assertNotEquals(original, new Read(original.key(), original.packageName(), original.posted(),
                original.app(), original.conversation(), original.text(), new Endpoint(null, "different")));
    }
}

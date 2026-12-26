package vn.jovi.assistant;

import vn.jovi.assistant.MessageNotifications.Read;
import vn.jovi.assistant.MessageNotifications.ReplyTarget;

/** Main-thread state. Reading and being able to reply are separate steps. */
final class MessageReadSession {
    private Read selected;
    private ReplyTarget delivered;
    private Runnable invalidateReader;

    Read selected() { return selected; }

    void begin(Read next, Runnable invalidate) {
        clear();
        selected = next;
        invalidateReader = invalidate;
    }

    // Identity matters even when two consecutive requests read the exact same notification.
    boolean complete(Read source, long now) {
        if (source == null || source != selected || delivered != null) return false;
        invalidateReader = null;
        if (source.endpoint() == null) {
            selected = null;
        } else {
            delivered = new ReplyTarget(source.key(), source.packageName(), source.posted(),
                    source.app(), source.conversation(), now);
        }
        return true;
    }

    ReplyTarget target(long now) {
        if (delivered != null && !MessagePrivacy.fresh(now, delivered.readAt())) clear();
        return delivered;
    }

    void clear() {
        Runnable invalidate = invalidateReader;
        invalidateReader = null;
        selected = null;
        delivered = null;
        if (invalidate != null) invalidate.run();
    }
}

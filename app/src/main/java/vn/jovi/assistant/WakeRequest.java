package vn.jovi.assistant;

import java.util.UUID;

/** Only the latest notification can start a turn. All calls run on the main thread. */
final class WakeRequest {
    static final long LIFETIME_MS = 30_000;
    private String token;
    private long issued;
    private long generation;

    String issue(long now, long commandGeneration) {
        issued = now;
        generation = commandGeneration;
        token = UUID.randomUUID().toString();
        return token;
    }

    void clear() { token = null; }

    boolean consume(String supplied, long now, long commandGeneration) {
        if (token == null || !token.equals(supplied)) return false;
        clear();
        return generation == commandGeneration && now >= issued && now - issued < LIFETIME_MS;
    }
}

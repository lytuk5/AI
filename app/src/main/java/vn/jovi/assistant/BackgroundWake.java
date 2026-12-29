package vn.jovi.assistant;

import android.media.AudioManager;

/** Policy for the wake foreground service. Never stores audio, app names or device IDs. */
final class BackgroundWake {
    static final int FIRST_RETRY_MS = 250;
    static final int UNLOCK_LAUNCH_MS = 1500;
    static final int UNLOCK_SETTLE_MS = 300;
    static final int UNLOCK_RECHECK_MS = 150;
    static final int UNLOCK_HOLD_MS = 1200;

    enum Input {
        PREPARING, LISTENING, NO_SIGNAL, SILENCED, RETRYING;

        boolean interrupted() {
            return this == NO_SIGNAL || this == SILENCED || this == RETRYING;
        }
    }

    private BackgroundWake() {}

    // Includes ringing, cellular calls, VoIP and Android call redirection.
    // No phone state permission or call metadata is needed.
    static boolean callMode(int mode) {
        return mode != AudioManager.MODE_NORMAL;
    }

    static boolean holdCpu(boolean optedIn, boolean interactive, boolean blocked) {
        return optedIn && !interactive && !blocked;
    }

    // Each read fits 100 ms. Stay below that while idle and shorten the poll
    // once speech begins so the final pause is observed promptly.
    static int pollDelay(boolean inPhrase, boolean silenced) {
        if (silenced) return 100;
        return inPhrase ? 30 : 80;
    }

    static boolean lostStream(int samples, long lastRead, long now) {
        // Even a positive read after a multi-second scheduler gap can be a
        // stale fragment from the two-second hardware queue.
        return samples < 0 || WakeStream.stalled(lastRead, now);
    }

    static Input input(boolean silenced, boolean missing) {
        if (silenced) return Input.SILENCED;
        return missing ? Input.NO_SIGNAL : Input.LISTENING;
    }

    // Audio already reached us for several seconds when the stream detects a
    // broken signal. Its own sampling backoff is enough. Reserve long waits
    // for a recorder which cannot start or deliver frames at all.
    static int retryDelay(int delay, boolean streamRetry, boolean interrupted) {
        return streamRetry || interrupted ? FIRST_RETRY_MS : delay;
    }

    static boolean reopen(Input input, boolean sourceRemoved) {
        return sourceRemoved || input.interrupted();
    }

    // The unlock animation may outlive keyguard dismissal. Do not race the
    // pending panel with a new wake recorder, or extend the original deadline.
    static long unlockHoldUntil(long now, long deadline, long expectedTurn, long currentTurn) {
        if (expectedTurn != currentTurn || !WakeUnlockActivity.isFresh(now, deadline)) return 0;
        return Math.min(deadline, now + UNLOCK_HOLD_MS);
    }

    static boolean retryUnlock(long now, long holdUntil, int attempts) {
        return attempts < 5 && holdUntil > now && holdUntil - now > UNLOCK_RECHECK_MS;
    }

    // Android may quietly decline a background Activity launch. A delayed
    // launch must never open the microphone after the notification fallback.
    static boolean freshLaunch(long now, long issued, long expectedTurn, long currentTurn,
                               int sessions, boolean restored) {
        return issued >= 0 && now >= issued && (restored || now - issued < UNLOCK_LAUNCH_MS)
                && expectedTurn == currentTurn && sessions == 0;
    }
}

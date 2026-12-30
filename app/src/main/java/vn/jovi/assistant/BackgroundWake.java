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

    static boolean commandInProgress(int sessions, boolean offlineWorker) {
        // A cancelled UI session can finish before the native worker releases its recorder.
        return sessions > 0 || offlineWorker;
    }

    static boolean holdCpu(boolean optedIn, boolean interactive, boolean privacyBlocked,
                           boolean command, Input input) {
        // Digital silence alone is inconclusive. Some devices gate an otherwise
        // functional microphone to zeros in a quiet room.
        return holdCpu(optedIn, interactive, privacyBlocked || command
                || input == Input.SILENCED || input == Input.RETRYING);
    }

    static int pollDelay(boolean inPhrase, boolean silenced) {
        return pollDelay(inPhrase, silenced, false);
    }

    // AudioRecord buffers two seconds. Drain all queued 100 ms packets before
    // waiting again, so idle batching never skips parts of a spoken phrase.
    static int pollDelay(boolean inPhrase, boolean silenced, boolean savePower) {
        if (silenced) return savePower ? 250 : 100;
        if (savePower && !inPhrase) return 160;
        return inPhrase ? 30 : 80;
    }

    static int silenceCheckDelay(boolean inPhrase, boolean silenced) {
        // Probe more often during a possible wake. Recheck again before handoff.
        return silenced || inPhrase ? 100 : 400;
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

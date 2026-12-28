package vn.jovi.assistant;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;

import java.util.function.Consumer;

/**
 * Single foreground session, invoked on the main thread after consent and microphone permission.
 * The owner calls cancel on pause. Stop commits the pending utterance, cancel drops queued callbacks.
 * Audio is decoded in memory using the selected Vosk pack, never as assistant commands.
 */
final class ConversationMic {
    static final long LIMIT_MS = 10 * 60_000L;
    private final OfflineVoiceInput input;
    private final Consumer<String> segment;
    private boolean started;

    ConversationMic(Activity activity, Consumer<String> segment, Consumer<String> preview,
                    Runnable ready, Consumer<String> finished) {
        this.segment = segment;
        input = new OfflineVoiceInput(activity, new Handler(Looper.getMainLooper()),
                VoicePack.selected(activity), false, ready, preview, tail -> {
                    if (!tail.isEmpty()) segment.accept(tail);
                    finished.accept("");
                }, finished);
    }

    void start() {
        if (started) return;
        started = true;
        VoiceInput.closeActive();
        input.startConversation(segment);
    }

    void stop() {
        if (started) input.stop();
    }

    void cancel() {
        if (started) input.cancel();
    }
}

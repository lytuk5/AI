package vn.jovi.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;

import java.util.Collections;
import java.util.List;

// Use only an installed offline voice. Do not let Jovi hear its own prompts.
final class SpokenFeedback {
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean initialized;
    private boolean ready;
    private boolean paused;
    private Runnable onInitialized;
    private Runnable pending;
    private int turn;

    SpokenFeedback(Context context) {
        this.context = context;
        // stop() cancels pending turns, not the engine's initialization callback.
        Handler initialization = new Handler(Looper.getMainLooper());
        try {
            tts = new TextToSpeech(context, result -> initialization.post(() -> {
                if (tts == null) return;
                initialized = true;
                ready = result == TextToSpeech.SUCCESS;
                if (onInitialized != null) {
                    onInitialized.run();
                    onInitialized = null;
                }
                if (pending != null) {
                    handler.removeCallbacks(pending);
                    pending.run();
                }
            }));
        } catch (RuntimeException unavailable) {
            initialized = true;
        }
    }

    void whenInitialized(Runnable callback) {
        if (initialized) callback.run();
        else onInitialized = callback;
    }

    void stop() {
        turn++;
        pending = null;
        handler.removeCallbacksAndMessages(null);
        try {
            if (tts != null && ready) tts.stop();
        } catch (RuntimeException unavailable) {
            ready = false;
        } finally {
            if (paused) {
                paused = false;
                WakeService.resumeWake();
            }
        }
    }

    void destroy() {
        stop();
        onInitialized = null;
        try {
            if (tts != null) tts.shutdown();
        } catch (RuntimeException unavailable) {
            // The system may already have removed the engine.
        }
        tts = null;
        ready = false;
    }

    List<Voice> availableVoices() {
        return ready && tts != null ? SpeechPace.installed(context, tts) : Collections.emptyList();
    }

    void say(String message, Runnable end) {
        stop();
        if (!WakeService.canHearCommand(context)) return;
        int id = turn;
        if (!initialized) {
            // The first answer can arrive before Android has bound the TTS engine.
            pending = () -> {
                pending = null;
                if (id == turn && WakeService.canHearCommand(context)) speak(message, end, id);
            };
            handler.postDelayed(pending, 850);
            return;
        }
        speak(message, end, id);
    }

    private void speak(String message, Runnable end, int id) {
        String name = "main-" + id;
        Runnable done = () -> {
            if (turn != id) return;
            stop();
            if (end != null && WakeService.canHearCommand(context)) end.run();
        };
        if (!ready || tts == null) {
            handler.post(done);
            return;
        }
        try {
            for (var voice : SpeechPace.voices(context, tts)) {
                if (tts.setVoice(voice) != TextToSpeech.SUCCESS) continue;
                SpeechPace.apply(context, tts);
                int status = tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                    @Override public void onStart(String utterance) {}
                    @Override public void onDone(String utterance) {
                        if (name.equals(utterance)) handler.postDelayed(done, 250);
                    }
                    @Override public void onStop(String utterance, boolean interrupted) {
                        if (name.equals(utterance)) handler.post(done);
                    }
                    @Override public void onError(String utterance) {
                        if (name.equals(utterance)) handler.post(done);
                    }
                });
                if (status != TextToSpeech.SUCCESS) break;
                WakeService.pauseForCommand();
                paused = true;
                if (tts.speak(GeminiQuestion.spokenAnswer(message), TextToSpeech.QUEUE_FLUSH,
                        SpeechPace.parameters(context), name) == TextToSpeech.SUCCESS) {
                    handler.postDelayed(done, SpeechPace.timeoutMillis(end == null, SpeechPace.rate(context)));
                    return;
                }
                break;
            }
        } catch (RuntimeException unavailable) {
            // The engine can disappear between querying and speaking. Finish the turn below.
        }
        handler.post(done);
    }
}

package vn.jovi.assistant;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

// Use only an installed offline voice. Do not let Jovi hear its own prompts.
final class SpokenFeedback {
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private TextToSpeech tts;
    private boolean ready;
    private boolean paused;
    private int turn;

    SpokenFeedback(Context context) {
        this.context = context;
        tts = new TextToSpeech(context, result -> new Handler(Looper.getMainLooper()).post(() ->
                ready = tts != null && result == TextToSpeech.SUCCESS));
    }

    void stop() {
        turn++;
        handler.removeCallbacksAndMessages(null);
        if (tts != null && ready) tts.stop();
        if (paused) {
            paused = false;
            WakeService.resumeWake();
        }
    }

    void destroy() {
        stop();
        if (tts != null) tts.shutdown();
        tts = null;
        ready = false;
    }

    java.util.List<android.speech.tts.Voice> availableVoices() {
        return ready && tts != null ? SpeechPace.voices(context, tts) : java.util.Collections.emptyList();
    }

    void say(String message, Runnable end) {
        stop();
        if (!WakeService.canHearCommand(context)) return;
        if (!ready || tts == null) {
            if (end != null) handler.postDelayed(end, 850);
            return;
        }
        int id = turn;
        String name = "main-" + id;
        Runnable done = () -> {
            if (turn != id) return;
            stop();
            if (end != null && WakeService.canHearCommand(context)) end.run();
        };
        for (var voice : availableVoices()) {
            if (tts.setVoice(voice) != TextToSpeech.SUCCESS) continue;
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utterance) {}
                @Override public void onDone(String utterance) { if (name.equals(utterance)) handler.postDelayed(done, 250); }
                @Override public void onError(String utterance) { if (name.equals(utterance)) handler.post(done); }
            });
            WakeService.pauseForCommand();
            paused = true;
            SpeechPace.apply(context, tts);
            if (tts.speak(GeminiQuestion.spokenAnswer(message), TextToSpeech.QUEUE_FLUSH, SpeechPace.parameters(context), name) == TextToSpeech.SUCCESS) {
                handler.postDelayed(done, end != null ? 30000L : 100000L);
                return;
            }
            break;
        }
        handler.postDelayed(done, 850);
    }
}

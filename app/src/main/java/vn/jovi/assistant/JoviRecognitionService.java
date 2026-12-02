package vn.jovi.assistant;

import android.app.KeyguardManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;
import java.util.Locale;

public final class JoviRecognitionService extends RecognitionService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private VietnameseVoiceInput input;

    @Override protected void onStartListening(Intent request, Callback callback) {
        String language = request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE);
        if (language == null) language = getResources().getConfiguration().getLocales().get(0).getLanguage();
        if (!Locale.forLanguageTag(language).getLanguage().equals("vi")
                || getSystemService(KeyguardManager.class).isKeyguardLocked()) {
            fail(callback, SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        if (input != null) {
            fail(callback, SpeechRecognizer.ERROR_RECOGNIZER_BUSY);
            return;
        }
        input = new VietnameseVoiceInput(this, handler, false, () -> {
            try { callback.readyForSpeech(new Bundle()); }
            catch (RemoteException failure) { onCancel(callback); }
        }, null, phrase -> {
            input = null;
            var results = new Bundle();
            var alternatives = new ArrayList<String>();
            alternatives.add(phrase);
            results.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, alternatives);
            try { callback.results(results); }
            catch (RemoteException ignored) {}
        }, message -> {
            input = null;
            fail(callback, SpeechRecognizer.ERROR_NO_MATCH);
        });
        input.start();
    }

    @Override protected void onStopListening(Callback callback) {
        if (input != null) input.stop();
    }

    @Override protected void onCancel(Callback callback) {
        if (input != null) input.cancel();
        input = null;
    }

    @Override public void onDestroy() {
        onCancel(null);
        super.onDestroy();
    }

    private static void fail(Callback callback, int code) {
        try { callback.error(code); }
        catch (RemoteException ignored) {}
    }
}

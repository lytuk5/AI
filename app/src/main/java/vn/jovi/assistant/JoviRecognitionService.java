package vn.jovi.assistant;

import android.Manifest;
import android.content.pm.PackageManager;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

public final class JoviRecognitionService extends RecognitionService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private OfflineVoiceInput input;
    private Callback owner;

    private boolean hasPermission() {
        return PolicyConsent.accepted(this) && checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    @Override protected void onStartListening(Intent request, Callback callback) {
        if (!hasPermission()) {
            fail(callback, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
            return;
        }
        if (request == null || !WakeService.canHearCommand(this)) {
            fail(callback, SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        if (input != null) {
            fail(callback, SpeechRecognizer.ERROR_RECOGNIZER_BUSY);
            return;
        }
        String language;
        try {
            language = request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE);
        } catch (RuntimeException malformed) {
            fail(callback, SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        VoicePack pack = language == null ? VoicePack.selected(this) : VoicePack.forTag(language);
        if (pack == null) {
            fail(callback, android.os.Build.VERSION.SDK_INT >= 31
                    ? SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED : SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        if (!pack.available(this)) {
            fail(callback, android.os.Build.VERSION.SDK_INT >= 31
                    ? SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE : SpeechRecognizer.ERROR_CLIENT);
            return;
        }
        owner = callback;
        input = new OfflineVoiceInput(this, handler, pack, false, () -> {
            if (owner != callback) return;
            if (!hasPermission() || !WakeService.canHearCommand(this)) {
                onCancel(callback);
                fail(callback, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
                return;
            }
            try { callback.readyForSpeech(new Bundle()); }
            catch (RemoteException failure) { onCancel(callback); }
        }, null, phrase -> {
            if (owner != callback) return;
            owner = null;
            input = null;
            if (!hasPermission() || !WakeService.canHearCommand(this)) {
                fail(callback, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
                return;
            }
            var results = new Bundle();
            var alternatives = new ArrayList<String>();
            alternatives.add(phrase);
            results.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, alternatives);
            try { callback.results(results); }
            catch (RemoteException ignored) {}
        }, message -> {
            if (owner != callback) return;
            owner = null;
            input = null;
            fail(callback, hasPermission() && WakeService.canHearCommand(this)
                    ? SpeechRecognizer.ERROR_NO_MATCH : SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
        });
        input.start();
    }

    @Override protected void onStopListening(Callback callback) {
        if (owner == callback && input != null) input.stop();
    }

    @Override protected void onCancel(Callback callback) {
        if (callback != null && owner != callback) return;
        owner = null;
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

package vn.jovi.assistant;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.lang.ref.WeakReference;
import java.text.Normalizer;
import java.util.List;
import java.util.function.Consumer;

final class VoiceInput {
    private static final float MIN_CONFIDENCE = .35f;
    private static WeakReference<VoiceInput> active = new WeakReference<>(null);
    private final Context context;
    private final boolean appCommands;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable timeout;
    private Runnable lockCheck;
    private SpeechRecognizer recognizer;
    private OfflineVoiceInput offline;

    VoiceInput(Context context) {
        this(context, context instanceof MainActivity);
    }

    VoiceInput(Context context, boolean appCommands) {
        this.context = context;
        this.appCommands = appCommands;
    }

    void listen(Runnable ready, Consumer<String> result, Consumer<String> error) {
        listen(false, ready, null, result, error);
    }

    void listenInPanel(Runnable ready, Consumer<String> partial, Consumer<String> result, Consumer<String> error) {
        // PREFER_OFFLINE does not prevent Android's provider from using the network.
        // Follow-ups and dictation are local even if the panel's first command was opted in.
        listen(allowPanelProvider(appCommands, WakeAlias.systemSpeechEnabled(context)), ready, partial, result, error);
    }

    static boolean allowPanelProvider(boolean initialCommand, boolean optedIn) {
        return initialCommand && optedIn;
    }

    private void listen(boolean preferAndroid, Runnable ready, Consumer<String> partial,
                        Consumer<String> result, Consumer<String> error) {
        closeActive();
        if (!WakeService.canHearCommand(context)) {
            error.accept(context.getString(R.string.wake_unlock));
            return;
        }
        active = new WeakReference<>(this);
        if (!preferAndroid) {
            startOffline(ready, partial, result, error);
            return;
        }
        Consumer<String> unavailable = ignored -> {
            active = new WeakReference<>(this);
            startOffline(ready, partial, result, error);
        };
        try {
            if (Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
            } else if (SpeechRecognizer.isRecognitionAvailable(context)) {
                recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            }
        } catch (RuntimeException failure) {
            android.util.Log.w("Jovi", "Could not create speech recognition", failure);
        }
        if (recognizer == null) {
            unavailable.accept(context.getString(R.string.recognizer_missing));
            return;
        }
        SpeechRecognizer session = recognizer;
        Turn turn = new Turn();
        WakeService.pauseForCommand();
        lockCheck = new Runnable() {
            @Override public void run() {
                if (canContinue(session, error)) handler.postDelayed(this, 250);
            }
        };
        handler.postDelayed(lockCheck, 250);
        timeout = () -> {
            if (!canContinue(session, error)) return;
            close();
            // Never restart the microphone for another full window after a silent turn.
            (turn.mayFallBack() ? unavailable : error).accept(context.getString(R.string.voice_timeout));
        };
        handler.postDelayed(timeout, 12000);
        RecognitionListener listener = new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle extras) {
                if (canContinue(session, error) && !turn.ready && !turn.ended) {
                    turn.ready = true;
                    ready.run();
                }
            }
            @Override public void onBeginningOfSpeech() {
                if (recognizer == session && !turn.spoke && !turn.ended && timeout != null) {
                    turn.spoke = true;
                    handler.removeCallbacks(timeout);
                    handler.postDelayed(timeout, 12000);
                }
            }
            @Override public void onRmsChanged(float rms) {
                if (recognizer == session && !turn.ended && Float.isFinite(rms)) HomeUi.meter((rms + 2f)/12f);
            }
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() { turn.ended = true; }
            @Override public void onPartialResults(Bundle extras) {
                if (extras == null || turn.ended || !canContinue(session, error)) return;
                String phrase = transcript(extras, false);
                if (turn.newPreview(phrase)) {
                    onBeginningOfSpeech(); // Some providers only report a partial transcript.
                    if (partial != null) partial.accept(phrase);
                }
            }
            @Override public void onEvent(int type, Bundle extras) {}
            @Override public void onError(int code) {
                if (!canContinue(session, error)) return;
                close();
                android.util.Log.w("Jovi", "Speech recognition error: " + code);
                int message = switch (code) {
                    case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> R.string.permission_hint;
                    case SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> R.string.voice_network;
                    case SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                         SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> R.string.voice_language;
                    case SpeechRecognizer.ERROR_AUDIO, SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                         SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS,
                         SpeechRecognizer.ERROR_CLIENT,
                         SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> R.string.voice_busy;
                    default -> R.string.no_command;
                };
                if (turn.mayFallBack() && message != R.string.permission_hint && message != R.string.no_command) {
                    unavailable.accept(context.getString(message));
                } else {
                    error.accept(context.getString(message));
                }
            }
            @Override public void onResults(Bundle extras) {
                if (!canContinue(session, error)) return;
                close();
                String phrase = transcript(extras, true);
                if (phrase == null) {
                    error.accept(context.getString(R.string.no_command));
                } else {
                    result.accept(phrase);
                }
            }
        };
        try {
            session.setRecognitionListener(listener);
        } catch (RuntimeException failure) {
            close();
            unavailable.accept(context.getString(R.string.recognizer_missing));
            return;
        }
        Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, VoicePack.selected(context).tag)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partial != null);
        WakeService.whenMicrophoneReleased(handler, () -> canContinue(session, error),
                () -> startRecognition(session, request, unavailable), () -> {
                    close();
                    error.accept(context.getString(R.string.voice_busy));
                });
    }

    private boolean canContinue(SpeechRecognizer session, Consumer<String> error) {
        if (recognizer != session) return false;
        boolean unlocked = WakeService.canHearCommand(context);
        if (unlocked && allowPanelProvider(appCommands, WakeAlias.systemSpeechEnabled(context))) return true;
        close();
        error.accept(context.getString(unlocked ? R.string.command_cancelled : R.string.wake_unlock));
        return false;
    }

    private void startOffline(Runnable ready, Consumer<String> partial, Consumer<String> result,
                              Consumer<String> error) {
        offline = new OfflineVoiceInput(context, handler, VoicePack.selected(context), appCommands, ready, partial, phrase -> {
            close();
            result.accept(phrase);
        }, message -> {
            close();
            error.accept(message);
        });
        offline.start();
    }

    private void startRecognition(SpeechRecognizer session, Intent request, Consumer<String> error) {
        try {
            session.startListening(request);
        } catch (RuntimeException failure) {
            close();
            android.util.Log.w("Jovi", "Could not start speech recognition", failure);
            error.accept(context.getString(R.string.voice_busy));
        }
    }

    static String command(String phrase) { return CommandParser.command(phrase); }

    static boolean canRetryAfterTimeout(boolean ready, boolean spoke) {
        return !ready && !spoke;
    }

    // Per Android recognition request. Interim text is display-only, even if the final result is empty.
    static final class Turn {
        boolean ready, spoke, ended;
        private String preview;

        boolean newPreview(String phrase) {
            if (ended || phrase == null || phrase.equals(preview)) return false;
            preview = phrase;
            return true;
        }

        boolean mayFallBack() {
            return !ended && preview == null && canRetryAfterTimeout(ready, spoke);
        }
    }

    private static String transcript(Bundle extras, boolean complete) {
        if (extras == null) return null;
        try {
            return firstPhrase(extras.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION),
                    complete ? extras.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES) : null);
        } catch (RuntimeException invalidProviderData) {
            // No provider data in logs, and no command on malformed input.
            return null;
        }
    }

    static String firstPhrase(List<String> phrases) { return firstPhrase(phrases, null); }

    // Preserve provider order. A weak first result must never promote an alternative command.
    static String firstPhrase(List<String> phrases, float[] confidence) {
        if (phrases == null) return null;
        for (int i = 0; i < phrases.size(); i++) {
            String phrase = phrases.get(i);
            if (phrase == null || phrase.trim().isEmpty()) continue;
            String normalized = Normalizer.normalize(phrase.trim(), Normalizer.Form.NFC);
            if (confidence != null && i < confidence.length) {
                float score = confidence[i];
                // Android specifies -1 for unavailable confidence. Providers may omit the array.
                if (score != -1f && !(score >= MIN_CONFIDENCE && score <= 1f)
                        && !CommandParser.isCancel(command(normalized))) return null;
            }
            return normalized;
        }
        return null;
    }

    static boolean inUse() { return active.get() != null; }

    static void closeActive() {
        VoiceInput current = active.get();
        if (current != null) current.close();
    }

    void close() {
        if (active.get() == this) active.clear();
        if (offline != null) {
            offline.cancel();
            offline = null;
        }
        if (timeout != null) {
            handler.removeCallbacks(timeout);
            timeout = null;
        }
        if (lockCheck != null) {
            handler.removeCallbacks(lockCheck);
            lockCheck = null;
        }
        if (recognizer != null) {
            SpeechRecognizer active = recognizer;
            recognizer = null;
            try {
                active.destroy();
            } catch (RuntimeException failure) {
                android.util.Log.w("Jovi", "Could not release Android speech recognizer", failure);
            } finally {
                WakeService.resumeWake();
            }
        }
    }
}

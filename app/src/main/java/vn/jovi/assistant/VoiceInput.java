package vn.jovi.assistant;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognitionSupport;
import android.speech.RecognitionSupportCallback;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;

import java.lang.ref.WeakReference;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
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
    private Runnable speechTail;
    private SpeechRecognizer recognizer;
    private boolean needsProviderConsent;
    private OfflineVoiceInput offline;
    private Meter meter;

    interface Meter { void level(float value); }

    // Optional scalar-only display sink. The offline recorder calls it on its own thread.
    void setMeter(Meter sink) { meter = sink; }

    VoiceInput(Context context) {
        this(context, context instanceof MainActivity);
    }

    VoiceInput(Context context, boolean appCommands) {
        this.context = context;
        this.appCommands = appCommands;
    }

    // Only for an editable text field. A draft must never enter the command path.
    void dictate(Runnable ready, Consumer<String> partial, Consumer<String> result, Consumer<String> error) {
        if (appCommands) throw new IllegalStateException("Dictation must be text-only");
        closeActive();
        if (!WakeService.canHearCommand(context)) {
            error.accept(context.getString(R.string.mic_interrupted));
            return;
        }
        active = new WeakReference<>(this);
        offline = new OfflineVoiceInput(context, handler, VoicePack.selected(context), false, ready, partial,
                phrase -> { close(); result.accept(phrase); },
                message -> { close(); error.accept(message); });
        offline.startDictation();
    }

    // The user explicitly interrupted a spoken answer. Hold wake detection while
    // the speaker drains. No microphone opens during this short, cancellable gap.
    void afterSpeech(SpokenFeedback speaker, Runnable next) {
        closeActive();
        active = new WeakReference<>(this);
        WakeService.pauseForCommand();
        speaker.stop();
        speechTail = () -> {
            if (speechTail == null || active.get() != this) return;
            speechTail = null;
            active.clear();
            try {
                next.run();
            } finally {
                WakeService.resumeWake();
            }
        };
        if (!handler.postDelayed(speechTail, 250L)) close();
    }

    void listen(Runnable ready, Consumer<String> result, Consumer<String> error) {
        listen(false, ready, null, result, error, null);
    }

    void listenCommand(Runnable ready, Consumer<String> partial, Consumer<String> result, Consumer<String> error) {
        listenCommand(ready, partial, result, error, null);
    }

    void listenCommand(Runnable ready, Consumer<String> partial, Consumer<String> result,
                       Consumer<String> error, Consumer<String> reviewSuggestion) {
        listen(false, ready, partial, result, error, reviewSuggestion);
    }

    void listenInPanel(Runnable ready, Consumer<String> partial, Consumer<String> result, Consumer<String> error) {
        // PREFER_OFFLINE does not prevent Android's provider from using the network.
        // Follow-ups and dictation are local even if the panel's first command was opted in.
        listen(allowPanelProvider(appCommands, WakeAlias.systemSpeechEnabled(context)),
                ready, partial, result, error, null);
    }

    static boolean allowPanelProvider(boolean initialCommand, boolean optedIn) {
        return initialCommand && optedIn;
    }

    enum Engine { OFFLINE, ON_DEVICE, SYSTEM }

    static Engine engine(boolean initialCommand, boolean onDevice, boolean allowSystemProvider) {
        if (!initialCommand) return Engine.OFFLINE;
        if (onDevice) return Engine.ON_DEVICE;
        return allowSystemProvider ? Engine.SYSTEM : Engine.OFFLINE;
    }

    private void listen(boolean allowSystemProvider, Runnable ready, Consumer<String> partial,
                        Consumer<String> result, Consumer<String> error, Consumer<String> reviewSuggestion) {
        closeActive();
        if (!WakeService.canHearCommand(context)) {
            error.accept(context.getString(R.string.wake_unlock));
            return;
        }
        active = new WeakReference<>(this);
        // Initial commands may use Android's strictly on-device recognizer. Follow-ups
        // and dictation use only the bundled local decoders. Never infer network permission from availability.
        Consumer<String> unavailable = ignored -> {
            active = new WeakReference<>(this);
            startOffline(ready, partial, result, error, reviewSuggestion);
        };
        needsProviderConsent = false;
        try {
            // Prefer the packaged Vietnamese model for consistent offline commands.
            boolean useBundledVietnamese = VoicePack.selected(context) == VoicePack.VI
                    && android.os.Process.is64Bit();
            boolean localAvailable = appCommands && !useBundledVietnamese && Build.VERSION.SDK_INT >= 31
                    && SpeechRecognizer.isOnDeviceRecognitionAvailable(context);
            Engine selected = engine(appCommands, localAvailable, allowSystemProvider);
            if (Build.VERSION.SDK_INT >= 31 && selected == Engine.ON_DEVICE) {
                recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context);
            } else if (selected == Engine.SYSTEM && SpeechRecognizer.isRecognitionAvailable(context)) {
                needsProviderConsent = true;
                recognizer = SpeechRecognizer.createSpeechRecognizer(context);
            }
        } catch (RuntimeException failure) {
            android.util.Log.w("Jovi", "Could not create speech recognition", failure);
        }
        if (recognizer == null) {
            startOffline(ready, partial, result, error, reviewSuggestion);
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
        // A recognizer may be installed but unavailable in the selected language.
        // Limit startup separately from the user's speaking time.
        handler.postDelayed(timeout, 3500);
        RecognitionListener listener = new RecognitionListener() {
            @Override public void onReadyForSpeech(Bundle extras) {
                if (canContinue(session, error) && !turn.ready && !turn.ended) {
                    turn.ready = true;
                    if (!turn.spoke && timeout != null) {
                        handler.removeCallbacks(timeout);
                        handler.postDelayed(timeout, 12_000);
                    }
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
                if (recognizer == session && !turn.ended && Float.isFinite(rms)) {
                    if (context instanceof MainActivity) HomeUi.meter((rms + 2f) / 12f);
                    if (meter != null) meter.level((rms + 2f) / 12f);
                }
            }
            @Override public void onBufferReceived(byte[] buffer) {}
            @Override public void onEndOfSpeech() {
                if (!canContinue(session, error) || !turn.end() || timeout == null) return;
                // A provider can report the endpoint but fail to return a final
                // transcript. Bound the wait without running the last preview.
                handler.removeCallbacks(timeout);
                handler.postDelayed(timeout, Turn.FINAL_RESULT_MS);
                if (context instanceof MainActivity && appCommands && partial != null) {
                    partial.accept(context.getString(R.string.voice_processing));
                }
            }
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
        Intent request = commandRequest(context)
                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partial != null);
        WakeService.whenMicrophoneReleased(handler, () -> canContinue(session, error),
                () -> {
                    if (!needsProviderConsent && Build.VERSION.SDK_INT >= 33) {
                        checkLocalLanguage(session, request, unavailable, error);
                    } else {
                        startRecognition(session, request, unavailable);
                    }
                }, () -> {
                    close();
                    error.accept(context.getString(R.string.voice_busy));
                });
    }

    @androidx.annotation.RequiresApi(33)
    private void checkLocalLanguage(SpeechRecognizer session, Intent request,
                                    Consumer<String> unavailable, Consumer<String> error) {
        try {
            session.checkRecognitionSupport(request, context.getMainExecutor(), new RecognitionSupportCallback() {
                @Override public void onSupportResult(RecognitionSupport support) {
                    if (!canContinue(session, error)) return;
                    VoicePack requested = VoicePack.forTag(request.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE));
                    for (String tag : support.getInstalledOnDeviceLanguages()) {
                        if (requested != null && VoicePack.forTag(tag) == requested) {
                            startRecognition(session, request, unavailable);
                            return;
                        }
                    }
                    close();
                    unavailable.accept(context.getString(R.string.voice_language));
                }

                @Override public void onError(int code) {
                    if (!canContinue(session, error)) return;
                    // Some on-device providers cannot enumerate languages. They may
                    // still support direct recognition, as on API 31 and 32.
                    if (code == SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT) {
                        startRecognition(session, request, unavailable);
                    } else {
                        close();
                        unavailable.accept(context.getString(R.string.voice_language));
                    }
                }
            });
        } catch (RuntimeException unavailableSupport) {
            close();
            unavailable.accept(context.getString(R.string.voice_language));
        }
    }

    // The system dialog and the opted-in panel use the same language, pause hints and
    // final-result policy. Do not send contacts, installed apps or profile data as hints.
    static Intent commandRequest(Context context) {
        VoicePack pack = VoicePack.selected(context);
        Intent request = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, pack.tag)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3);
        if (pack == VoicePack.VI) {
            request.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                            (long) CommandPause.read(context))
                    .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 900L);
            if (Build.VERSION.SDK_INT >= 33) {
                request.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, new ArrayList<>(Arrays.asList(
                        "Jovi", "YouTube", "TikTok", "Zalo", "Messenger", "WhatsApp",
                        "báo thức", "hẹn giờ", "đèn pin", "thời tiết", "bản đồ", "máy ảnh")));
            }
        }
        return request;
    }

    static String systemResult(Intent data) {
        if (data == null) return null;
        try {
            return firstPhrase(data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS),
                    data.getFloatArrayExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES));
        } catch (RuntimeException invalidProviderData) {
            return null;
        }
    }

    private boolean canContinue(SpeechRecognizer session, Consumer<String> error) {
        if (recognizer != session) return false;
        boolean unlocked = WakeService.canHearCommand(context);
        if (unlocked && (!needsProviderConsent || allowPanelProvider(appCommands, WakeAlias.systemSpeechEnabled(context)))) return true;
        close();
        error.accept(context.getString(unlocked ? R.string.command_cancelled : R.string.wake_unlock));
        return false;
    }

    private void startOffline(Runnable ready, Consumer<String> partial, Consumer<String> result,
                              Consumer<String> error, Consumer<String> reviewSuggestion) {
        offline = new OfflineVoiceInput(context, handler, VoicePack.selected(context), appCommands, ready, partial, phrase -> {
            close();
            result.accept(phrase);
        }, message -> {
            close();
            error.accept(message);
        });
        offline.setMeter(meter);
        if (!appCommands) {
            offline.startFollowUp();
            return;
        }
        offline.start(reviewSuggestion == null ? null : suggestion -> {
            close();
            reviewSuggestion.accept(suggestion);
        });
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
        static final int FINAL_RESULT_MS = 2000;
        boolean ready, spoke, ended;
        private String preview;

        boolean end() {
            if (ended) return false;
            ended = true;
            return true;
        }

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
                if (SpeechCommandPolicy.conflictingAlternative(phrases, confidence, i)) return null;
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
        if (speechTail != null) {
            handler.removeCallbacks(speechTail);
            speechTail = null;
            WakeService.resumeWake();
        }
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

package vn.jovi.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.util.function.Consumer;

final class OfflineVoiceInput {
    private static final int SAMPLE_RATE = 16000;
    private static final class Grammar {
        static final String REVIEW = new JSONArray(SpeechCommandPolicy.HINTS).toString();
    }

    // Constrained vocabulary can sound convincing even on unrelated input. Only
    // decode it when the caller provides an explicit, editable review destination.
    private Consumer<String> review;
    private boolean needsReview;
    private final Context context;
    private final boolean appCommands;
    private final WakeAlias trial;
    private final VoicePack pack;
    private final Consumer<String> partial;
    private final Handler handler;
    private final Runnable ready;
    private final Consumer<String> result;
    private final Consumer<String> error;
    private volatile boolean cancelled;
    private volatile boolean stopRequested;
    private boolean started;
    private boolean recordingStarted;
    private boolean wakeHeld;
    private VoiceRecorder inherited;
    private short[] combined;
    private volatile int previewRevision;
    private int signalFailure;
    private VoiceInput.Meter meter;

    void setMeter(VoiceInput.Meter sink) { meter = sink; }


    private void releaseInherited() {
        if (combined != null) {
            java.util.Arrays.fill(combined, (short) 0);
            combined = null;
        }
        VoiceRecorder unused = inherited;
        inherited = null;
        if (unused != null) {
            try {
                unused.release();
            } catch (RuntimeException disconnected) {
                // A failed handoff must not leave the wake session permanently paused.
                if (BuildConfig.DEBUG) Log.w("JoviVoice", "Could not release unused recorder");
            }
        }
    }
    // A non-null sink keeps listening across Vosk endpoints. Only the UI thread publishes text.
    private Consumer<String> segments;
    private boolean delivered;

    OfflineVoiceInput(Context context, Handler handler, VoicePack pack, boolean appCommands, Runnable ready,
                         Consumer<String> partial, Consumer<String> result, Consumer<String> error) {
        this(context, handler, pack, appCommands, ready, partial, result, error, null);
    }

    OfflineVoiceInput(Context context, Handler handler, VoicePack pack, boolean appCommands, Runnable ready,
                      Consumer<String> partial, Consumer<String> result, Consumer<String> error, WakeAlias trial) {
        this.trial = trial;
        this.context = context;
        this.handler = handler;
        this.pack = pack;
        this.appCommands = appCommands && pack == VoicePack.VI;
        this.ready = ready;
        this.partial = partial;
        this.result = result;
        this.error = error;
    }

    private boolean dictating;
    private boolean followUp;

    void startFollowUp() {
        if (started || cancelled || dictating || appCommands || segments != null || trial != null) return;
        followUp = true;
        start();
    }

    void startDictation() {
        if (started || cancelled || trial != null || appCommands) return;
        dictating = true;
        start();
    }

    void startConversation(Consumer<String> sink) {
        segments = sink;
        start();
    }

    void start() { start(null); }

    void start(Consumer<String> reviewSuggestion) {
        if (started || cancelled) return;
        if (appCommands && pack == VoicePack.VI) review = reviewSuggestion;
        started = true;
        if (!pack.available(context)) {
            handler.post(() -> finish("", R.string.mini_pack_required));
            return;
        }
        WakeService.pauseForCommand();
        wakeHeld = true;
        // Only the first local Vietnamese command may use a live wake recorder.
        if (appCommands && pack == VoicePack.VI && trial == null && segments == null && android.os.Process.is64Bit()) {
            if (WakeService.openingQuestion()) {
                combined = WakeService.takePanelQuestion();
                if (combined == null) {
                    handler.post(() -> finish("", R.string.one_breath_retry));
                    return;
                }
            } else {
                inherited = WakeService.takePanelMicrophone();
            }
        }
        Runnable begin = () -> {
            if (!WakeService.canHearCommand(context)) {
                releaseInherited();
                finish("", R.string.wake_unlock);
                return;
            }
            recordingStarted = true;
            WakeService.setOfflineWorker(true);
            try {
                new Thread(this::recognize, "Jovi Offline speech").start();
            } catch (RuntimeException unavailable) {
                releaseInherited();
                WakeService.setOfflineWorker(false);
                finish("", busyMessage());
            }
        };
        if (inherited != null || combined != null) begin.run();
        else WakeService.whenMicrophoneReleased(handler, () -> !cancelled, begin,
                () -> finish("", busyMessage()));
    }

    private int busyMessage() {
        return segments == null ? R.string.voice_busy : R.string.conversation_mic_busy;
    }

    void cancel() {
        if (cancelled) return;
        cancelled = true;
        if (!recordingStarted) releaseWake();
    }

    // UI thread. A cancelled startup can still have a pending finish callback.
    private void releaseWake() {
        if (!wakeHeld) return;
        wakeHeld = false;
        WakeService.resumeWake();
    }

    void stop() {
        if (!started || cancelled || stopRequested) return;
        stopRequested = true;
        if (!recordingStarted) finish("", noSpeechMessage());
    }

    private int noSpeechMessage() {
        return segments == null && !dictating ? R.string.no_command : R.string.conversation_mic_empty;
    }

    private void recognize() {
        String text = "";
        int message = trial == null ? noSpeechMessage() : R.string.alias_miss;
        try {
            if ((appCommands || dictating) && pack == VoicePack.VI && trial == null && segments == null
                    && android.os.Process.is64Bit()) {
                CommandDecoders.prepare(context);
                if (!dictating) CommandDecoders.prepareCheck(context);
                if (combined != null) {
                    message = R.string.one_breath_retry;
                    if (partial != null) handler.post(() -> {
                        if (!cancelled && !stopRequested && WakeQuery.enabled(context))
                            partial.accept(context.getString(R.string.voice_processing));
                    });
                    text = WakeQuery.decode(context, combined, () ->
                            !cancelled && !stopRequested && WakeQuery.enabled(context));
                } else {
                    text = listen(null, null, null);
                }
            } else {
                var path = SpeechModel.directory(context, pack.cache, pack.asset,
                        pack.folder, () -> !cancelled && !stopRequested);
                if (!cancelled && !stopRequested) {
                    try (Model model = new Model(path.getAbsolutePath());
                         Recognizer recognizer = trial == null ? new Recognizer(model, SAMPLE_RATE) : null;
                         Recognizer hints = review == null || android.os.Process.is64Bit() ? null
                                 : new Recognizer(model, SAMPLE_RATE, Grammar.REVIEW)) {
                        if (trial == null && (appCommands || followUp)) recognizer.setWords(true);
                        if (hints != null) hints.setWords(true);
                        if (trial == null && (appCommands || dictating || followUp)) {
                            // The Vietnamese pack can end an utterance after just 0.5 s.
                            // Allow a pause between a verb and its object or time.
                            recognizer.setEndpointerDelays(12f, CommandPause.read(context) / 1000f, 20f);
                        }
                        text = listen(recognizer, hints, model);
                    }
                }
            }
        } catch (CommandMic.Silenced muted) {
            message = R.string.mic_interrupted;
        } catch (SecurityException failure) {
            message = R.string.permission_hint;
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError failure) {
            message = busyMessage();
            // A malformed result exception can include the transcript.
            if (segments == null) Log.w("Jovi", "Offline speech recognition failed: " + failure.getClass().getSimpleName());
        }
        releaseInherited();
        String phrase = text;
        int errorMessage = signalFailure != 0 ? signalFailure : message;
        handler.post(() -> {
            WakeService.setOfflineWorker(false);
            finish(phrase, errorMessage);
        });
    }

    private boolean captureAllowed() {
        if (cancelled || stopRequested || !WakeService.canHearCommand(context)) return false;
        // Some drivers report an uninitialized recorder instead of throwing when
        // the permission changes. Do not reopen it on a different source.
        if (context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) throw new SecurityException();
        return true;
    }

    @SuppressLint("MissingPermission") // captureAllowed also checks permission on every startup attempt.
    private String listen(Recognizer recognizer, Recognizer hints,
                          Model model) throws Exception {
        if (cancelled || stopRequested || !WakeService.canHearCommand(context)) return "";
        int bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (bufferSize <= 0) throw new IllegalStateException("Unsupported microphone format");
        CommandDecoders.Attempt pending = null;
        VietnameseSpeech speech = (appCommands || dictating || followUp) && pack == VoicePack.VI && trial == null && segments == null
                ? new VietnameseSpeech(CommandPause.read(context)) : null;
        short[] samples = new short[1600];
        VoiceRecorder handoff = inherited;
        inherited = null;
        VoiceRecorder mic = CommandMic.open(handoff, trial != null || !appCommands,
                Math.max(bufferSize, SAMPLE_RATE * 4), VoiceRecorder.Devices::acquire, this::captureAllowed);
        if (mic == null) return "";
        long startedAt = SystemClock.elapsedRealtime();
        long lastVoice = 0;
        // Optional VAD may extend the pause for a soft correction. A prediction alone
        // never creates a command. Release its native state even on privacy changes.
        try (SileroGuard guard = speech != null ? SileroGuard.open(context) : null;
             WakeVoiceGate gate = trial == null ? null : new WakeVoiceGate(SileroGuard.open(context));
             WakeDetector detector = trial == null ? null : new WakeDetector(model, trial, false,
                     () -> WakeService.mediaActive(context),
                     pack != VoicePack.VI || !android.os.Process.is64Bit() ? null :
                         (pcm, length) -> CommandDecoders.verifyCall(context, pcm, length, trial,
                             () -> captureAllowed() && !WakeService.mediaActive(context)))) {
            if (cancelled || stopRequested || !WakeService.canHearCommand(context)) return "";
            if (BuildConfig.DEBUG && mic == handoff) Log.d("JoviVoice", "Continuing wake recorder");
            handler.post(() -> { if (!cancelled && !stopRequested && WakeService.canHearCommand(context)) ready.run(); });
            long lastRead = SystemClock.elapsedRealtime();
            long deadline = lastRead + (segments != null ? ConversationMic.LIMIT_MS : trial == null ? 12000 : 7000);
            int segmentSamples = 0;
            InputContinuity input = new InputContinuity();
            long latestEnd = lastRead + 18_000;
            boolean heardSpeech = false;
            long lastPreview = 0;
            long nextLockCheck = 0;
            String preview = "";
            while (!cancelled && !stopRequested && SystemClock.elapsedRealtime() < deadline) {
                if (SystemClock.elapsedRealtime() >= nextLockCheck) {
                    if (!captureAllowed()) return "";
                    // Abort a silenced stream instead of treating a call, privacy switch,
                    // or microphone takeover as the end of a partial instruction.
                    if (mic.silenced()) {
                        signalFailure = R.string.mic_interrupted;
                        return "";
                    }
                    nextLockCheck = SystemClock.elapsedRealtime() + 200;
                }
                int count = mic.read(samples, 0, samples.length, AudioRecord.READ_NON_BLOCKING);
                if (count < 0) {
                    if (speech != null || trial != null) signalFailure = R.string.mic_interrupted;
                    throw new IllegalStateException("AudioRecord read: " + count);
                }
                if (count == 0) {
                    if (InputContinuity.stalled(lastRead, SystemClock.elapsedRealtime())) {
                        if (speech != null || trial != null) signalFailure = R.string.mic_interrupted;
                        throw new IllegalStateException("Microphone stalled");
                    }
                    Thread.sleep(speech != null ? speech.nextReadDelayMs() : 20);
                    continue;
                }
                lastRead = SystemClock.elapsedRealtime();
                if (trial != null || speech != null) input.observe(samples, count);
                if (segments == null) {
                    long energy = 0;
                    for (int i = 0; i < count; i++) energy += samples[i] * samples[i];
                    float level = (float) Math.sqrt(energy / (double) count) / 4000f;
                    HomeUi.meter(level);
                    if (meter != null) meter.level(level);
                } else {
                    segmentSamples += count;
                }
                if (detector != null) {
                    // The tester owns this mic. It cannot dispatch a command or
                    // retain a suffix even when the background option is on.
                    gate.process(samples, count);
                    MicHandoff match = detector.accept(samples, count, mic);
                    if (match == null) continue;
                    match.decline();
                    if (mic.silenced()) throw new CommandMic.Silenced();
                    return captureAllowed() ? detector.matchedPhrase() : "";
                }
                // The restricted decoder can endpoint earlier. Finalize it only at the
                // unrestricted endpoint, so an early app name cannot replace a longer request.
                if (speech != null) {
                    // The two decoders may each take seconds on a slow phone. Keep
                    // reading the microphone until the whole turn has been captured.
                    int previous = speech.revision();
                    speech.append(samples, count);
                    speech.extendVoice(guard.append(samples, count));
                    if (speech.revision() > previous) lastVoice = lastRead;
                    if (!heardSpeech && speech.hasSpeech()) {
                        heardSpeech = true;
                        deadline = Math.min(latestEnd, lastRead + 12_000);
                    }
                    if (pending != null && !pending.current(speech)) {
                        pending.discard();
                        pending = null;
                        if (!preview.isEmpty()) {
                            preview = "";
                            showDraft("");
                        }
                    }
                    if (recognizer == null && pending == null && speech.canDecode()) {
                        pending = new CommandDecoders.Attempt(context, speech, dictating);
                    }
                    if (!speech.ended()) {
                        if (pending != null && partial != null && preview.isEmpty()
                                && lastRead - lastVoice >= 500 && lastRead - lastPreview >= 90) {
                            lastPreview = lastRead;
                            String draft = pending.preview();
                            if (draft != null && !draft.isBlank() && draft.length() <= 120
                                    && !SensitiveData.privateQuery(draft)) {
                                preview = draft;
                                showDraft(draft);
                            }
                        }
                        continue;
                    }
                    previewRevision++;
                    if (mic.silenced()) {
                        signalFailure = R.string.mic_interrupted;
                        return "";
                    }
                    mic.stop();
                    if (cancelled || stopRequested || !WakeService.canHearCommand(context)) return "";
                    if (partial != null) handler.post(() -> {
                        if (!cancelled && !stopRequested && WakeService.canHearCommand(context))
                            partial.accept(context.getString(R.string.voice_processing));
                    });
                    if (recognizer == null) {
                        if (pending == null) return "";
                        long start = SystemClock.elapsedRealtime();
                        try {
                            return pending.result(speech, this::captureAllowed,
                                    review != null, () -> needsReview = true);
                        } finally {
                            if (BuildConfig.DEBUG) Log.d("JoviVoice", "endpointMs=" + (start - lastVoice)
                                    + " waitMs=" + (SystemClock.elapsedRealtime() - start));
                        }
                    }
                    speech.feed(recognizer, hints);
                } else if (hints != null) {
                    hints.acceptWaveForm(samples, count);
                }
                boolean endpoint = speech == null && recognizer.acceptWaveForm(samples, count);
                // Bound the decoder even if speech never pauses. A reset starts a fresh utterance.
                if (endpoint || speech != null || segmentSamples >= 30 * SAMPLE_RATE) {
                    JSONObject segment = new JSONObject(endpoint ? recognizer.getResult() : recognizer.getFinalResult());
                    String text = segment.optString("text").trim();
                    if (segments != null) {
                        if (!endpoint) recognizer.reset();
                        segmentSamples = 0;
                        preview = "";
                        publishSegment(text);
                        continue;
                    }
                    if (!text.isEmpty()) {
                        if (speech == null) {
                            if (mic.silenced()) throw new CommandMic.Silenced();
                            mic.stop();
                        }
                        if (followUp) {
                            // Preserve the entire answer unmodified, including a possible correction.
                            if (cancelled || stopRequested || !captureAllowed()) return "";
                            return SpeechCommandPolicy.reliable(text, scores(segment)) ? text : "";
                        }
                        if (!appCommands) return text;
                        if (cancelled || stopRequested || !WakeService.canHearCommand(context)) return "";
                        double[] scores = scores(segment);
                        if (hints != null) {
                            JSONObject suggestion = new JSONObject(hints.getFinalResult());
                            String candidate = suggestion.optString("text", "").trim();
                            if (SpeechCommandPolicy.shouldReview(text, scores, candidate, scores(suggestion))) {
                                needsReview = true;
                                return candidate;
                            }
                        }
                        return SpeechCommandPolicy.reliable(text, scores) ? SpeechCommandPolicy.normalizeDevicePhrase(text) : "";
                    }
                    if (speech != null) return "";
                    if (hints != null) hints.reset();
                }
                long now = SystemClock.elapsedRealtime();
                if ((partial != null || (appCommands && !heardSpeech)) && now - lastPreview >= 250) {
                    lastPreview = now;
                    String words = new JSONObject(recognizer.getPartialResult()).optString("partial");
                    if (!words.trim().isEmpty() && !words.equals(preview)) {
                        // A partial can extend one late-starting turn. It is never executed.
                        if ((appCommands || dictating) && !heardSpeech) {
                            heardSpeech = true;
                            deadline = Math.min(latestEnd, now + 12_000);
                        }
                        preview = words;
                        if (partial != null && (!dictating || (words.length() <= 120 && !SensitiveData.privateQuery(words)))) {
                            showDraft(words);
                        }
                    }
                }
            }
            // A hard time limit is not evidence that the user finished the command.
            // Do not execute a truncated prefix, e.g. before a correction or negation.
            if ((speech != null || trial != null) && input.emptyStream()) signalFailure = R.string.mic_empty;
            if (cancelled || trial != null || appCommands || dictating || followUp) return "";
            // Release audio capture before the potentially expensive last decode.
            if (mic.silenced()) throw new CommandMic.Silenced();
            mic.stop();
            if ((segments != null && segmentSamples == 0) || !WakeService.canHearCommand(context)) return "";
            return new JSONObject(recognizer.getFinalResult()).optString("text").trim();
        } finally {
            if (BuildConfig.DEBUG && speech != null && !speech.ended() && !cancelled)
                Log.d("JoviVoice", "incomplete speech=" + speech.hasSpeech() + " elapsedMs="
                        + (SystemClock.elapsedRealtime() - startedAt));
            if (pending != null) pending.discard();
            java.util.Arrays.fill(samples, (short) 0);
            if (speech != null) speech.reset();
            mic.release();
        }
    }

    private void showDraft(String text) {
        int version = ++previewRevision;
        handler.post(() -> {
            if (previewRevision == version && !cancelled && !stopRequested && WakeService.canHearCommand(context))
                partial.accept(text);
        });
    }

    private void publishSegment(String text) {
        handler.post(() -> {
            if (cancelled || !WakeService.canHearCommand(context)) return;
            if (!text.isEmpty()) {
                delivered = true;
                segments.accept(text);
            }
            if (!cancelled && partial != null) partial.accept("");
        });
    }

    static double[] scores(JSONObject segment) {
        var details = segment.optJSONArray("result");
        if (details == null) return new double[0];
        double[] scores = new double[details.length()];
        for (int i = 0; i < scores.length; i++) {
            JSONObject word = details.optJSONObject(i);
            scores[i] = word == null ? Double.NaN : word.optDouble("conf", Double.NaN);
        }
        return scores;
    }

    static boolean mayUseOpenGrammar(String text) {
        return switch (CommandParser.command(text)) {
            case "mở", "mở ứng dụng", "vào", "vào ứng dụng", "open", "open the app" -> true;
            default -> false;
        };
    }

    private void finish(String text, int message) {
        releaseWake();
        if (cancelled) return;
        cancelled = true;
        if (!WakeService.canHearCommand(context)) error.accept(context.getString(
                dictating && WakeService.canUseText(context) ? R.string.mic_interrupted : R.string.wake_unlock));
        else if (text.isEmpty() && !(delivered && message == R.string.conversation_mic_empty))
            error.accept(context.getString(message));
        else if (needsReview) review.accept(text);
        else result.accept(text);
    }
}

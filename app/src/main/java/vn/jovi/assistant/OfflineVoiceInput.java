package vn.jovi.assistant;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.SystemClock;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

final class OfflineVoiceInput {
    private static final int SAMPLE_RATE = 16000;
    private static final Set<String> OPEN_COMMANDS = new HashSet<>(Arrays.asList("open youtube", "open tiktok",
            "open messenger", "open zalo", "open whatsapp", "open messages"));
    private static final class Grammar {
        static final String OPEN = openGrammar();
    }

    private static String openGrammar() {
        var phrases = new JSONArray().put("[unk]");
        for (String verb : new String[]{"mở", "mở ứng dụng", "vào", "vào ứng dụng"}) {
            for (String app : new String[]{"youtube", "iu túp", "du túp", "tích tóc",
                    "tin nhắn", "gia lô", "messenger", "oát áp"}) {
                phrases.put(verb + " " + app);
            }
        }
        return phrases.toString();
    }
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

    void startConversation(Consumer<String> sink) {
        segments = sink;
        start();
    }

    void start() {
        if (started || cancelled) return;
        started = true;
        WakeService.pauseForCommand();
        WakeService.whenMicrophoneReleased(handler, () -> !cancelled, () -> {
            if (!WakeService.canHearCommand(context)) {
                finish("", R.string.wake_unlock);
                return;
            }
            recordingStarted = true;
            WakeService.setOfflineWorker(true);
            try {
                new Thread(this::recognize, "Jovi Offline speech").start();
            } catch (RuntimeException unavailable) {
                WakeService.setOfflineWorker(false);
                finish("", busyMessage());
            }
        }, () -> finish("", busyMessage()));
    }

    private int busyMessage() {
        return segments == null ? R.string.voice_busy : R.string.conversation_mic_busy;
    }

    void cancel() {
        if (cancelled) return;
        cancelled = true;
        if (started && !recordingStarted) WakeService.resumeWake();
    }

    void stop() {
        if (!started || cancelled || stopRequested) return;
        stopRequested = true;
        if (!recordingStarted) finish("", noSpeechMessage());
    }

    private int noSpeechMessage() {
        return segments == null ? R.string.no_command : R.string.conversation_mic_empty;
    }

    private void recognize() {
        String text = "";
        int message = trial == null ? noSpeechMessage() : R.string.alias_miss;
        try {
            var path = SpeechModel.directory(context, pack.cache, pack.asset,
                    pack.folder, () -> !cancelled && !stopRequested);
            if (!cancelled && !stopRequested) {
                try (Model model = new Model(path.getAbsolutePath());
                     Recognizer recognizer = trial == null ? new Recognizer(model, SAMPLE_RATE)
                             : new Recognizer(model, SAMPLE_RATE, trial.grammar());
                     Recognizer appOpener = appCommands
                             ? new Recognizer(model, SAMPLE_RATE, Grammar.OPEN) : null) {
                    if (trial != null) recognizer.setWords(true);
                    if (appOpener != null) appOpener.setWords(true);
                    text = listen(recognizer, appOpener);
                }
            }
        } catch (SecurityException failure) {
            message = R.string.permission_hint;
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError failure) {
            message = busyMessage();
            // A malformed result exception can include the transcript.
            if (segments == null) Log.w("Jovi", "Offline speech recognition failed: " + failure.getClass().getSimpleName());
        }
        String phrase = text;
        int errorMessage = message;
        handler.post(() -> {
            WakeService.setOfflineWorker(false);
            finish(phrase, errorMessage);
        });
    }

    @SuppressLint("MissingPermission") // Both voice entry points check RECORD_AUDIO before starting.
    private String listen(Recognizer recognizer, Recognizer appOpener) throws Exception {
        if (cancelled || stopRequested || !WakeService.canHearCommand(context)) return "";
        int bufferSize = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (bufferSize <= 0) throw new IllegalStateException("Unsupported microphone format");
        AudioRecord mic = new AudioRecord(trial == null ? MediaRecorder.AudioSource.VOICE_RECOGNITION
                : MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(bufferSize, 6400));
        try {
            if (cancelled || stopRequested || !WakeService.canHearCommand(context)) return "";
            mic.startRecording();
            if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                throw new IllegalStateException("Offline microphone did not start recording");
            }
            handler.post(() -> { if (!cancelled && !stopRequested && WakeService.canHearCommand(context)) ready.run(); });
            short[] samples = new short[1600];
            long lastRead = SystemClock.elapsedRealtime();
            long deadline = lastRead + (segments != null ? ConversationMic.LIMIT_MS : trial == null ? 12000 : 7000);
            int segmentSamples = 0;
            JSONObject openResult = null;
            long lastPreview = 0;
            long nextLockCheck = 0;
            String preview = "";
            while (!cancelled && !stopRequested && SystemClock.elapsedRealtime() < deadline) {
                if (SystemClock.elapsedRealtime() >= nextLockCheck) {
                    if (!WakeService.canHearCommand(context)) return "";
                    nextLockCheck = SystemClock.elapsedRealtime() + 200;
                }
                int count = mic.read(samples, 0, samples.length, AudioRecord.READ_NON_BLOCKING);
                if (count < 0) throw new IllegalStateException("AudioRecord read: " + count);
                if (count == 0) {
                    if (WakeStream.stalled(lastRead, SystemClock.elapsedRealtime()))
                        throw new IllegalStateException("Microphone stalled");
                    Thread.sleep(20);
                    continue;
                }
                lastRead = SystemClock.elapsedRealtime();
                if (segments == null) {
                    long energy = 0;
                    for (int i = 0; i < count; i++) energy += samples[i] * samples[i];
                    HomeUi.meter((float) Math.sqrt(energy / (double) count) / 4000f);
                } else {
                    segmentSamples += count;
                }
                if (appOpener != null && appOpener.acceptWaveForm(samples, count)) {
                    JSONObject segment = new JSONObject(appOpener.getResult());
                    if (!segment.optString("text").trim().isEmpty()) openResult = segment;
                }
                boolean endpoint = recognizer.acceptWaveForm(samples, count);
                // Bound the decoder even if speech never pauses. A reset starts a fresh utterance.
                if (endpoint || segmentSamples >= 30 * SAMPLE_RATE) {
                    JSONObject segment = new JSONObject(endpoint ? recognizer.getResult() : recognizer.getFinalResult());
                    String text = segment.optString("text").trim();
                    if (segments != null) {
                        if (!endpoint) recognizer.reset();
                        segmentSamples = 0;
                        preview = "";
                        publishSegment(text);
                        continue;
                    }
                    if (trial != null) {
                        if (trial.detected(segment)) return text;
                        continue;
                    }
                    if (!text.isEmpty()) {
                        mic.stop();
                        return chooseResult(text, appOpener, openResult);
                    }
                    // An empty endpoint must not lend its app name to the next utterance.
                    openResult = null;
                }
                long now = SystemClock.elapsedRealtime();
                if (partial != null && now - lastPreview >= 250) {
                    lastPreview = now;
                    String words = new JSONObject(recognizer.getPartialResult()).optString("partial");
                    if (!words.trim().isEmpty() && !words.equals(preview)) {
                        preview = words;
                        handler.post(() -> {
                            if (!cancelled && !stopRequested && WakeService.canHearCommand(context)) partial.accept(words);
                        });
                    }
                }
            }
            if (cancelled || trial != null) return "";
            // Release audio capture before the potentially expensive last decode.
            mic.stop();
            if ((segments != null && segmentSamples == 0) || !WakeService.canHearCommand(context)) return "";
            String text = new JSONObject(recognizer.getFinalResult()).optString("text").trim();
            return chooseResult(text, appOpener, openResult);
        } finally {
            mic.release();
        }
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

    private static String chooseResult(String text, Recognizer appOpener, JSONObject completed)
            throws org.json.JSONException {
        if (appOpener == null || OPEN_COMMANDS.contains(CommandParser.appCommand(text))) return text;
        if (!mayUseOpenGrammar(text)) return text;

        JSONObject result = completed == null ? new JSONObject(appOpener.getFinalResult()) : completed;
        String candidate = result.optString("text");
        if (!OPEN_COMMANDS.contains(CommandParser.appCommand(candidate))) return text;

        var details = result.optJSONArray("result");
        if (details == null || details.length() == 0) return text;
        double total = 0;
        for (int i = 0; i < details.length(); i++) {
            double confidence = details.getJSONObject(i).optDouble("conf", 0);
            if (!(confidence >= 0.6 && confidence <= 1)) return text;
            total += confidence;
        }
        return total / details.length() >= 0.8 ? candidate : text;
    }

    static boolean mayUseOpenGrammar(String text) {
        return switch (CommandParser.command(text)) {
            case "", "mở", "mở ứng dụng", "vào", "vào ứng dụng", "open", "open the app" -> true;
            default -> false;
        };
    }

    private void finish(String text, int message) {
        WakeService.resumeWake();
        if (cancelled) return;
        cancelled = true;
        if (!WakeService.canHearCommand(context)) error.accept(context.getString(R.string.wake_unlock));
        else if (text.isEmpty() && !(delivered && message == R.string.conversation_mic_empty))
            error.accept(context.getString(message));
        else result.accept(text);
    }
}

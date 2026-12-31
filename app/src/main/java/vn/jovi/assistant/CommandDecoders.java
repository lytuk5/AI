package vn.jovi.assistant;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.util.Arrays;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** Separate, serial owners for the native models. Only short-lived copies of an
 * unlocked command go to the workers. No microphone or Activity is held here. */
final class CommandDecoders {
    private static final String ASSET_ROOT = "vi-asr/";
    private static final int RATE = VietnameseSpeech.RATE;
    private static final class Worker {
        private final ScheduledThreadPoolExecutor queue;
        private ScheduledFuture<?> release;

        Worker(String name) {
            queue = new ScheduledThreadPoolExecutor(1, r -> new Thread(r, name));
            queue.setRemoveOnCancelPolicy(true);
        }

        synchronized <T> Future<T> submit(Callable<T> task, Runnable free) {
            if (release != null) release.cancel(false);
            Future<T> result = queue.submit(task);
            release = queue.schedule(free, 90, TimeUnit.SECONDS);
            return result;
        }
    }

    private static final Worker PRIMARY = new Worker("Jovi Vietnamese");
    private static final Worker CHECK = new Worker("Jovi command check");
    private static OfflineRecognizer primary;
    private static Model secondary;

    private CommandDecoders() {}

    static void prepare(Context context) {
        if (!android.os.Process.is64Bit() || VoicePack.selected(context) != VoicePack.VI) return;
        var app = context.getApplicationContext();
        PRIMARY.submit(() -> { loadPrimary(app); return null; }, CommandDecoders::dropPrimary);
    }

    static void prepareCheck(Context context) {
        var app = context.getApplicationContext();
        CHECK.submit(() -> { loadCheck(app); return null; }, CommandDecoders::dropCheck);
    }

    private static void loadPrimary(Context app) {
        if (primary != null || !VoicePack.VI.available(app)) return;
        String root = BuildConfig.MINI
                ? new java.io.File(app.getNoBackupFilesDir(), VoicePack.VI.cache + "/vi-asr").getPath() + "/"
                : ASSET_ROOT;
        try {
            var model = new OfflineModelConfig();
            model.setTransducer(new OfflineTransducerModelConfig(
                    root + "encoder-epoch-12-avg-8.int8.onnx",
                    root + "decoder-epoch-12-avg-8.onnx",
                    root + "joiner-epoch-12-avg-8.int8.onnx"));
            model.setTokens(root + "tokens.txt");
            model.setNumThreads(2);
            var config = new OfflineRecognizerConfig();
            config.setModelConfig(model);
            primary = new OfflineRecognizer(BuildConfig.MINI ? null : app.getAssets(), config);
        } catch (LinkageError | RuntimeException e) {
            Log.w("Jovi", "Vietnamese model unavailable: " + e.getClass().getSimpleName());
        }
    }

    // Only the short, unlocked local wake segment can reach this worker.
    // Do not run command parsing, corrections, a provider or any actions here.
    static String verifyCall(Context context, short[] audio, int length, WakeAlias alias,
                              BooleanSupplier active) throws InterruptedException {
        if (!active.getAsBoolean() || length < RATE || length > WakeAudio.CALL_LIMIT || length > audio.length)
            return "";
        var app = context.getApplicationContext();
        float[] input = new float[length];
        for (int i = 0; i < length; i++) input[i] = audio[i] / 32768f;
        long until = SystemClock.elapsedRealtime() + 1400;
        Future<String> decision = PRIMARY.submit(() -> {
            try {
                if (!active.getAsBoolean() || SystemClock.elapsedRealtime() >= until) return "";
                loadPrimary(app);
                if (primary == null || !active.getAsBoolean() || SystemClock.elapsedRealtime() >= until)
                    return "";
                var stream = primary.createStream();
                try {
                    stream.acceptWaveform(input, RATE);
                    primary.decode(stream);
                    if (!active.getAsBoolean()) return "";
                    String result = WakeQuery.normalize(primary.getResult(stream).getText());
                    return alias.completeCall(result) ? result : "";
                } finally {
                    stream.release();
                }
            } catch (LinkageError | RuntimeException ignored) {
                return "";
            } finally {
                Arrays.fill(input, 0f);
            }
        }, CommandDecoders::dropPrimary);
        try {
            String result = decision.get(1400, TimeUnit.MILLISECONDS);
            return active.getAsBoolean() ? result : "";
        } catch (TimeoutException | ExecutionException ignored) {
            return "";
        }
    }

    private static void loadCheck(Context app) throws Exception {
        if (secondary != null) return;
        var pack = VoicePack.VI;
        var path = SpeechModel.directory(app, pack.cache, pack.asset, pack.folder, () -> true);
        secondary = new Model(path.getAbsolutePath());
    }

    private static void dropPrimary() {
        if (primary != null) primary.release();
        primary = null;
    }

    private static void dropCheck() {
        if (secondary != null) secondary.close();
        secondary = null;
    }

    static void clear() {
        PRIMARY.queue.execute(CommandDecoders::dropPrimary);
        CHECK.queue.execute(CommandDecoders::dropCheck);
    }

    static final class Attempt {
        private final Context appContext;
        private final boolean dictating;
        private final int revision;
        private final Future<String> best;
        private final Future<JSONObject> check;
        private volatile boolean stale;
        private volatile String preview;
        private volatile boolean skipCheck;

        Attempt(Context context, VietnameseSpeech capture) {
            this(context, capture, false);
        }

        Attempt(Context context, VietnameseSpeech capture, boolean dictating) {
            this.dictating = dictating;
            appContext = context.getApplicationContext();
            var app = appContext;
            revision = capture.revision();
            float[] signal = dictating ? capture.waveform() : SignalClarity.enhance(capture.commandWaveform());
            best = PRIMARY.submit(() -> {
                try {
                    if (stale) return "";
                    loadPrimary(app);
                    if (primary == null) return null;
                    if (stale) return "";
                    var stream = primary.createStream();
                    String words;
                    try {
                        stream.acceptWaveform(signal, RATE);
                        primary.decode(stream);
                        words = primary.getResult(stream).getText().trim().toLowerCase(java.util.Locale.ROOT);
                    } finally {
                        stream.release();
                    }
                    if (stale || words.isEmpty() || words.contains("<unk>")) return "";
                    // Never correct a noun or normalize a device command in an editable draft.
                    if (dictating) {
                        preview = words;
                        return words;
                    }
                    String phrase = SpeechCommandPolicy.normalizeDevicePhrase(words);
                    skipCheck = SpeechCommandPolicy.localQuestion(phrase);
                    preview = phrase;
                    return phrase;
                } catch (RuntimeException | LinkageError failure) {
                    dropPrimary();
                    return null;
                } finally {
                    Arrays.fill(signal, 0f);
                }
            }, CommandDecoders::dropPrimary);
            // Chat is text only. Avoid loading a second model unless Zipformer fails.
            check = dictating ? null : checkWithVosk(app, capture.checkAudio());
        }

        private Future<JSONObject> checkWithVosk(Context app, short[] pcm) {
            return CHECK.submit(() -> {
                try {
                    if (stale || skipCheck) return null;
                    loadCheck(app);
                    if (stale || skipCheck) return null;
                    try (Recognizer decoder = new Recognizer(secondary, RATE)) {
                        if (dictating) decoder.setEndpointerDelays(18f, 3f, 20f);
                        else decoder.setWords(true);
                        // Vosk can take seconds processing an entire buffer. Yield
                        // between chunks if speech resumes or the first model
                        // finished a read-only question. Never commit an interim
                        // endpoint or drop a correction after a pause.
                        short[] frame = new short[RATE / 5];
                        try {
                            for (int offset = 0; offset < pcm.length; offset += frame.length) {
                                if (stale || skipCheck) return null;
                                int count = Math.min(frame.length, pcm.length - offset);
                                System.arraycopy(pcm, offset, frame, 0, count);
                                decoder.acceptWaveForm(frame, count);
                            }
                        } finally {
                            Arrays.fill(frame, (short) 0);
                        }
                        if (stale || skipCheck) return null;
                        return new JSONObject(decoder.getFinalResult());
                    }
                } finally {
                    Arrays.fill(pcm, (short) 0);
                }
            }, CommandDecoders::dropCheck);
        }

        void discard() { stale = true; }

        // Display only. The microphone may still capture a correction and the
        // independent decoder may require review before this turn can run.
        String preview() { return stale || !best.isDone() ? null : preview; }

        boolean current(VietnameseSpeech audio) {
            return !stale && revision == audio.revision();
        }

        private boolean await(Future<?> work, VietnameseSpeech audio, BooleanSupplier active, long timeout)
                throws InterruptedException {
            while (!work.isDone() && SystemClock.elapsedRealtime() < timeout) {
                if (!current(audio) || !active.getAsBoolean()) return false;
                Thread.sleep(25);
            }
            return work.isDone() && current(audio) && active.getAsBoolean();
        }

        String result(VietnameseSpeech audio, BooleanSupplier active, boolean reviewable,
                      Runnable requireReview) throws Exception {
            long timeout = SystemClock.elapsedRealtime() + 12_000;
            if (!audio.ended() || !await(best, audio, active, timeout)) return "";
            String phrase = best.get();
            if (dictating) {
                if (phrase != null && !phrase.isBlank()) return phrase;
                Future<JSONObject> fallback = checkWithVosk(appContext, audio.checkAudio());
                if (!await(fallback, audio, active, timeout)) return "";
                JSONObject raw = fallback.get();
                return raw == null ? "" : raw.optString("text").trim();
            }
            if (phrase != null && (phrase.isEmpty() || skipCheck)) return phrase;
            if (!await(check, audio, active, timeout)) return "";
            JSONObject segment = check.get();
            if (segment == null) return "";
            String other = segment.optString("text").trim();
            if (phrase == null) {
                return SpeechCommandPolicy.reliable(other, OfflineVoiceInput.scores(segment))
                        ? SpeechCommandPolicy.normalizeDevicePhrase(other) : "";
            }
            if (other.isEmpty() || SpeechCommandPolicy.reviewDisagreement(phrase, other)) {
                if (!reviewable) return "";
                requireReview.run();
                return phrase;
            }
            return phrase;
        }
    }
}

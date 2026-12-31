package vn.jovi.assistant;

import android.content.Context;
import android.content.res.AssetManager;
import android.os.Process;

import com.k2fsa.sherpa.onnx.SileroVadModelConfig;
import com.k2fsa.sherpa.onnx.Vad;
import com.k2fsa.sherpa.onnx.VadModelConfig;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** One local VAD per recording. Command capture only extends on positives.
 * The wake listener uses the score separately to suppress persistent noise. */
final class SileroGuard implements AutoCloseable {
    private static final String MODEL = "vi-vad/silero_vad.onnx";
    private static final String DIGEST = "f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31";
    private static volatile boolean verified;
    // The V6 model consumes 512 fresh samples at 16 kHz plus the preceding
    // 64 samples. Sherpa's raw compute() carries recurrent state, not overlap.
    private static final int STEP = 512;
    private static final int OVERLAP = 64;
    private final float[] window = new float[OVERLAP + STEP];
    private int used;
    private int processed;
    private boolean candidate;
    private float lastScore;
    float lastScore() { return lastScore; }
    boolean available() { return engine != null; }
    private Engine engine;

    interface Engine {
        float score(float[] frame);
        void release();
    }

    SileroGuard(Engine engine) {
        this.engine = engine;
    }

    // Sherpa's native loader can exit on a malformed model, so check the
    // packaged asset before handing it to JNI. Cache only successful checks.
    private static boolean trusted(AssetManager assets) throws IOException, NoSuchAlgorithmException {
        if (verified) return true;
        var hash = MessageDigest.getInstance("SHA-256");
        try (var stream = assets.open(MODEL, AssetManager.ACCESS_STREAMING)) {
            byte[] buf = new byte[32768];
            int n;
            while ((n = stream.read(buf)) != -1) hash.update(buf, 0, n);
        }
        byte[] bytes = hash.digest();
        for (int i = 0; i < bytes.length; i++) {
            if (Character.forDigit((bytes[i] & 255) >>> 4, 16) != DIGEST.charAt(2 * i)
                    || Character.forDigit(bytes[i] & 15, 16) != DIGEST.charAt(2 * i + 1)) return false;
        }
        verified = true;
        return true;
    }

    static SileroGuard open(Context context) {
        try {
            if (Process.is64Bit() && trusted(context.getAssets())) {
                var config = new VadModelConfig();
                config.setSampleRate(16_000);
                config.setNumThreads(1);
                var silero = new SileroVadModelConfig();
                silero.setModel(MODEL);
                silero.setWindowSize(STEP);
                config.setSileroVadModelConfig(silero);
                var detector = new Vad(context.getAssets(), config);
                return new SileroGuard(new Engine() {
                    @Override public float score(float[] frame) { return detector.compute(frame); }
                    @Override public void release() { detector.release(); }
                });
            }
        } catch (IOException | NoSuchAlgorithmException | LinkageError | RuntimeException ignored) {
            // Optional guard. The normal speech detector stays active.
        }
        return new SileroGuard(null);
    }

    /** Absolute end sample of newly confirmed speech, or zero. Keep the
     * user's original PCM unchanged for both decoders and the noise gate. */
    int append(short[] pcm, int count) {
        if (engine == null) return 0;
        int confirmed = 0;
        try {
            int pos = 0;
            while (pos < count) {
                int size = Math.min(STEP - used, count - pos);
                for (int i = 0; i < size; i++)
                    window[OVERLAP + used + i] = pcm[pos + i] / 32768f;
                pos += size;
                used += size;
                if (used != STEP) continue;
                float probability = engine.score(window);
                if (!(probability >= 0 && probability <= 1)) {
                    close();
                    break;
                }
                lastScore = probability;
                processed = processed > Integer.MAX_VALUE - STEP ? STEP : processed + STEP;
                // Require two consecutive windows, avoiding isolated clicks.
                boolean positive = probability >= 0.5f;
                if (positive && candidate) confirmed = processed;
                candidate = positive;
                System.arraycopy(window, STEP, window, 0, OVERLAP);
                used = 0;
            }
        } catch (LinkageError | RuntimeException ignored) {
            close();
        }
        return confirmed;
    }

    @Override public void close() {
        var old = engine;
        engine = null;
        Arrays.fill(window, 0f);
        used = processed = 0;
        lastScore = 0;
        candidate = false;
        if (old == null) return;
        try {
            old.release();
        } catch (LinkageError | RuntimeException ignored) {
            // Never prevent recorder cleanup if the optional engine failed.
        }
    }
}

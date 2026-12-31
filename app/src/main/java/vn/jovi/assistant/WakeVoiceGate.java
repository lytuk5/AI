package vn.jovi.assistant;

import java.util.Arrays;

/**
 * Suppress sustained microphone noise before wake segmentation, after raw
 * route checks. Keep the last 192 ms for soft syllables before VAD onset.
 * The speech model cannot open the assistant. Only a complete phrase can open the assistant.
 */
final class WakeVoiceGate implements AutoCloseable {
    private static final int STEP = 512;
    private static final int HISTORY = 6;
    private final short[] delay = new short[HISTORY * STEP];
    private final short[] frame = new short[STEP];
    private final double[] levels = new double[24];
    private final double[] sorted = new double[levels.length];
    private final double[] recent = new double[4];
    private int recentIndex;
    private final SileroGuard vad;
    private int cursor, used, count, hold;
    private boolean noisy;
    private double power;
    private double floor;
    private float previous;
    private double gain = 1;
    private double target = 1;
    private double x1, x2, y1, y2;
    private static final double K = Math.tan(Math.PI * 115 / 16000);
    private static final double A = 1 / (1 + Math.sqrt(2) * K + K * K);
    private static final double B = 2 * (1 - K * K) * A;
    private static final double C = -(1 - Math.sqrt(2) * K + K * K) * A;

    WakeVoiceGate(SileroGuard vad) { this.vad = vad; }

    void process(short[] samples, int size) {
        if (!vad.available()) return;
        for (int i = 0; i < size; i++) {
            double x = samples[i];
            double y = A * (x - 2 * x1 + x2) + B * y1 + C * y2;
            x2 = x1;
            x1 = x;
            y2 = y1;
            y1 = y;
            short value = (short) Math.max(-32768, Math.min(32767, Math.round(y)));
            frame[used++] = value;
            power += (long) value * value;
            gain += (target - gain) / 40;
            samples[i] = (short) Math.round(delay[cursor] * gain);
            delay[cursor++] = value;
            if (cursor == delay.length) cursor = 0;
            if (used == STEP) {
                vad.append(frame, STEP);
                adjust(Math.sqrt(power / STEP), vad.lastScore());
                used = 0;
                power = 0;
            }
        }
    }

    private void adjust(double rms, float score) {
        // Detect a newly started fan or hiss before the 192 ms lookback
        // reaches the speech decoder. Waiting for a full 768 ms window
        // makes the actual name appear too late in an otherwise valid call.
        recent[recentIndex] = rms;
        recentIndex = (recentIndex + 1) % recent.length;
        double low = rms, high = rms;
        for (double value : recent) {
            low = Math.min(low, value);
            high = Math.max(high, value);
        }
        if (low >= 10 && high <= low * 1.28 && previous < .25f && score < .25f) {
            floor = low;
            noisy = true;
        }
        levels[count++] = rms;
        if (count == levels.length) {
            System.arraycopy(levels, 0, sorted, 0, count);
            Arrays.sort(sorted);
            // A single loud syllable cannot turn on noise suppression.
            double base = sorted[7];
            if (base >= 9 || low < 9) {
                if (base < floor || (score < .30f && previous < .30f)) floor = base;
            }
            noisy = floor >= (noisy ? 9 : 16);
            count = 0;
        }
        // Never raise the gate on a sustained voiced vowel. Allow a strong
        // transient to start a candidate even if the optional VAD is late.
        if ((score >= .40f && previous >= .30f)
                || (rms > 4 * floor && rms > 200 && (low < 10 || high > low * 1.28)))
            hold = HISTORY + 4;
        previous = score;
        target = !noisy || hold > 0 || !vad.available() ? 1 : 0;
        if (hold > 0) hold--;
    }

    @Override public void close() {
        vad.close();
        Arrays.fill(delay, (short) 0);
        Arrays.fill(frame, (short) 0);
        Arrays.fill(levels, 0);
        Arrays.fill(sorted, 0);
        Arrays.fill(recent, 0);
        x1 = x2 = y1 = y2 = power = 0;
    }
}

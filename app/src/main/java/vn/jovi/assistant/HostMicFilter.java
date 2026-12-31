package vn.jovi.assistant;

import java.util.Arrays;

/**
 * Android Emulator forwards the PC microphone without speech preprocessing.
 * High-pass the input and estimate steady noise on fixed 10 ms frames. Delay
 * the signal by 50 ms to preserve weak consonants before a stronger vowel.
 * This filter never runs on a handset or the injected recorder used by tests.
 */
final class HostMicFilter {
    private static final int FRAME = 160;
    private static final int LEAD = 5;
    private static final int WINDOW = 50;
    private final short[] pending = new short[FRAME * LEAD];
    private final double[] levels = new double[WINDOW];
    private final double[] ordered = new double[WINDOW];
    private int offset, frames, hold;
    private double x1, x2, y1, y2;
    private double energy, floor, gain = 1, step;
    private boolean strong;

    // 145 Hz Butterworth high pass, 16 kHz mono.
    private static final double K = Math.tan(Math.PI * 145 / 16000);
    private static final double A = 1 / (1 + Math.sqrt(2) * K + K * K);
    private static final double B = 2 * (1 - K * K) * A;
    private static final double C = -(1 - Math.sqrt(2) * K + K * K) * A;

    void process(short[] samples, int start, int size) {
        for (int i = start; i < start + size; i++) {
            double x = samples[i];
            double y = A * (x - 2 * x1 + x2) + B * y1 + C * y2;
            x2 = x1;
            x1 = x;
            y2 = y1;
            y1 = y;
            gain = Math.min(1, Math.max(0, gain + step));
            samples[i] = (short) Math.round(pending[offset] * gain);
            pending[offset++] = (short) Math.max(-32768, Math.min(32767, Math.round(y)));
            energy += y * y;
            if (offset % FRAME == 0) {
                adjust(Math.sqrt(energy / FRAME));
                if (offset == pending.length) offset = 0;
                energy = 0;
            }
        }
    }

    private void adjust(double rms) {
        levels[frames++] = rms;
        if (frames == WINDOW) {
            System.arraycopy(levels, 0, ordered, 0, WINDOW);
            Arrays.sort(ordered);
            // Use a lower percentile, but never let a packet of digital
            // silence or a single spoken syllable set the room level.
            double base = ordered[17];
            if (base > 0) {
                if (floor == 0) floor = base;
                else if (base < floor) floor = .35 * floor + .65 * base;
                else if (ordered[40] < 1.9 * base) floor = Math.min(base, 1.3 * floor + 10);
            }
            frames = 0;
        }
        // Two successive frames must rise above the floor. Keep the full
        // waveform through the word, including the gap between syllables.
        boolean loud = rms > 2.45 * floor;
        if (strong && loud) hold = LEAD + 10;
        strong = loud;
        double target = hold > 0 || floor < 30 ? 1 : Math.min(.3, 6 / floor);
        if (hold > 0) hold--;
        step = (target - gain) / FRAME;
    }

    void reset() {
        Arrays.fill(pending, (short) 0);
        Arrays.fill(levels, 0);
        Arrays.fill(ordered, 0);
        x1 = x2 = y1 = y2 = energy = floor = step = 0;
        offset = frames = hold = 0;
        strong = false;
        gain = 1;
    }
}

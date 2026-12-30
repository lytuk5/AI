package vn.jovi.assistant;

import static vn.jovi.assistant.VietnameseSpeech.FRAME;

/** Detect a change in the ambient sound without learning speech as the noise floor. */
final class SpeechBackground {
    static final int WINDOW = 12 * FRAME;
    private static final int BLOCK = VietnameseSpeech.RATE / 1000;
    private static final int BINS = 1 + (124 - 40) / 2;
    private static final double[] FACTORS = new double[BINS];
    static {
        for (int i = 0; i < BINS; i++) {
            FACTORS[i] = 2 * Math.cos(2 * Math.PI * (40 + 2 * i) / 1000);
        }
    }

    private final int[] blocks = new int[WINDOW / BLOCK];
    long floor;
    boolean hum;
    boolean quietRoom;

    void reset() {
        floor = 0;
        hum = false;
        quietRoom = false;
    }

    boolean measure(short[] data, int end, long gate) {
        reset();
        long low = Long.MAX_VALUE, high = 0, power = 0, change = 0;
        int start = end - WINDOW;
        for (int i = start; i < end; i += FRAME) {
            long frame = 0;
            for (int j = i; j < i + FRAME; j++) {
                frame += data[j] * data[j];
                long delta = data[j] - data[j - 1];
                change += delta * delta;
            }
            low = Math.min(low, frame);
            high = Math.max(high, frame);
            power += frame;
            if (high > 2 * low || high > 1400L * 1400 * FRAME) return false;
        }
        boolean broadband = change * 10 >= power * 18 && change * 10 <= power * 22;
        // Some recorders start with zero padding. A later measured quiet room
        // can calibrate weak speech, but zeros, dither and DC bias cannot.
        if (high <= 40L * 40 * FRAME && gate >= VietnameseSpeech.QUIET_POWER) {
            if (low > 4L * 4 * FRAME && broadband) {
                quietRoom = true;
                floor = high;
                return true;
            }
            return gate > VietnameseSpeech.QUIET_POWER;
        }
        if (high < gate && (gate <= VietnameseSpeech.QUIET_POWER || high * 2 >= gate)) return false;
        // Noisy airflow is broadband and nearly uncorrelated sample to sample.
        // Ignore steady vowels, DC offsets and sharp transients.
        if (broadband) {
            floor = high * 3 / 2;
            return true;
        }
        // A stationary motor can coexist with hiss. For uncorrelated noise
        // the first difference has twice its power. Discount that component
        // only while the correlated component still carries half the power.
        if (change > power || !narrowTone(data, start, power - change / 2)) return false;
        hum = true;
        floor = high * 3 / 2;
        return true;
    }

    // Look for a stable low-frequency tone using the Goertzel recurrence over
    // 1 ms blocks. Compare to the correlated energy so fricatives and speech with
    // a low fundamental cannot be mistaken for a motor merely by their pitch.
    private boolean narrowTone(short[] data, int start, long power) {
        for (int i = 0; i < blocks.length; i++) {
            int sum = 0;
            int index = start + i * BLOCK;
            for (int j = index; j < index + BLOCK; j++) sum += data[j];
            blocks[i] = sum;
        }
        for (double factor : FACTORS) {
            double last = 0, before = 0;
            for (int sum : blocks) {
                double next = sum + factor * last - before;
                before = last;
                last = next;
            }
            double energy = last * last + before * before - factor * last * before;
            if (2 * energy > 0.80 * WINDOW * power) {
                java.util.Arrays.fill(blocks, 0);
                return true;
            }
        }
        java.util.Arrays.fill(blocks, 0);
        return false;
    }

    long afterFilter(short[] data, int start) {
        // Exclude the attack of the high-pass filter.
        long highest = 0;
        for (int i = start + 3 * FRAME; i < start + WINDOW; i += FRAME) {
            long energy = 0;
            for (int j = i; j < i + FRAME; j++) energy += data[j] * data[j];
            highest = Math.max(highest, energy);
        }
        return highest * 3 / 2;
    }
}

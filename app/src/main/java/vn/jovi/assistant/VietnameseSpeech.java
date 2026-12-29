package vn.jovi.assistant;

import java.util.Arrays;

/** Retains one short command only in memory. Never used for background listening. */
final class VietnameseSpeech {
    static final int RATE = 16_000;
    private static final int FRAME = RATE / 100;
    private static final int CALIBRATION_FRAMES = 16;
    private static final long QUIET_POWER = 120L * 120 * FRAME;
    private static final long SOFT_POWER = 80L * 80 * FRAME;
    private final int pauseSamples;
    private final short[] audio = new short[18 * RATE];
    private int length;
    private boolean clipped;
    private long gate = QUIET_POWER;
    private final long[] calibration = new long[CALIBRATION_FRAMES];
    private boolean quietStart;
    private int first = -1;
    private int last;
    private int activeFrames;
    private int processed;

    VietnameseSpeech() {
        this((int) SpeechCommandPolicy.PAUSE_MS);
    }

    VietnameseSpeech(int pauseMs) {
        int selected = switch (pauseMs) {
            case 1400, 1950, 2700 -> pauseMs;
            default -> (int) SpeechCommandPolicy.PAUSE_MS;
        };
        pauseSamples = RATE * selected / 1000;
    }

    void append(short[] pcm, int count) {
        if (count > audio.length - length) {
            clipped = true;
            return;
        }
        System.arraycopy(pcm, 0, audio, length, count);
        length += count;
        // Keep frame boundaries independent of how many samples AudioRecord returns.
        while (processed + FRAME <= length) {
            long power = 0;
            for (int i = processed; i < processed + FRAME; i++) power += audio[i] * audio[i];
            if (processed < CALIBRATION_FRAMES * FRAME) {
                calibration[processed / FRAME] = power;
                if (processed + FRAME == CALIBRATION_FRAMES * FRAME) calibrate();
            }
            // A soft correction still invalidates a tentative command. Do not
            // lower the onset threshold for microphone zeros or unmeasured noise.
            if (quietStart && hasSpeech()) gate = SOFT_POWER;
            if (power >= gate) {
                if (first < 0) first = processed;
                activeFrames++;
                last = processed + FRAME;
            }
            processed += FRAME;
        }
    }

    private void calibrate() {
        // The recorder may start with one empty frame or a mechanical click.
        // Ignore those extrema, then freeze the noise estimate for this turn.
        Arrays.sort(calibration);
        long low = calibration[1];
        long high = calibration[CALIBRATION_FRAMES - 2];
        quietStart = high <= 40L * 40 * FRAME;
        if (quietStart && low > 4L * 4 * FRAME) {
            gate = SOFT_POWER;
        } else if (high >= QUIET_POWER * 2 / 3 && high <= 400L * 400 * FRAME
                && high <= 2 * low) {
            // A steady fan can hover just below the old threshold and cross
            // it repeatedly. A varying or loud onset could be immediate speech.
            gate = Math.max(QUIET_POWER, high * 3 / 2);
            first = -1;
            last = activeFrames = 0;
        }
        Arrays.fill(calibration, 0);
    }

    int nextReadDelayMs() {
        // Tighten the polling interval only in the final 100 ms of a pause.
        return hasSpeech() && length - last >= pauseSamples - 10 * FRAME ? 8 : 20;
    }

    // Only end a complete turn on sustained quiet following audible speech.
    boolean ended() {
        return !clipped && hasSpeech() && length - last >= pauseSamples;
    }

    // A completed utterance may still be intelligible to the second model
    // when Vosk has no words. Never run such a suggestion without confirmation.
    boolean canSuggest(boolean reviewAvailable, boolean supportsModel) {
        return reviewAvailable && supportsModel && ended();
    }

    boolean hasSpeech() {
        return activeFrames >= 20;
    }

    // The recorder is already stopped. Submit one complete utterance so an
    // intermediate Vosk endpoint cannot discard a later correction.
    void feed(org.vosk.Recognizer recognizer, org.vosk.Recognizer hints) {
        if (!ended()) throw new IllegalStateException("Incomplete command");
        if (hints != null) hints.acceptWaveForm(audio, length);
        recognizer.acceptWaveForm(audio, length);
    }

    void reset() {
        Arrays.fill(audio, 0, length, (short) 0);
        length = 0;
        clipped = false;
        gate = QUIET_POWER;
        quietStart = false;
        Arrays.fill(calibration, 0);
        first = -1;
        processed = last = activeFrames = 0;
    }

    // A revision identifies the end of actual speech, independent of trailing silence.
    // Any later audible frame immediately invalidates a speculative result.
    int revision() { return last; }

    boolean canDecode() {
        return !clipped && hasSpeech() && length - last >= 28 * FRAME;
    }

    float[] waveform() {
        int start = Math.max(0, first - 7 * FRAME);
        int end = Math.min(length, last + 16 * FRAME);
        float[] waveform = new float[end - start];
        for (int i = start; i < end; i++) waveform[i - start] = audio[i] / 32768f;
        return waveform;
    }

    short[] checkAudio() {
        int start = Math.max(0, first - 24 * FRAME);
        int end = Math.min(length, last + 28 * FRAME);
        return Arrays.copyOfRange(audio, start, end);
    }
}

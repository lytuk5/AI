package vn.jovi.assistant;

import java.util.Arrays;

/** Retains one short command only in memory. Never used for background listening. */
final class VietnameseSpeech {
    static final int RATE = 16_000;
    static final int FRAME = RATE / 100;
    private static final int MIN_ACTIVE_FRAMES = 20;
    private static final int CALIBRATION_FRAMES = 16;
    static final long QUIET_POWER = 120L * 120 * FRAME;
    private static final long SOFT_POWER = 80L * 80 * FRAME;
    private final int pauseSamples;
    private final short[] audio = new short[18 * RATE];
    private int length;
    private boolean clipped;
    private long gate = QUIET_POWER;
    private final long[] calibration = new long[CALIBRATION_FRAMES];
    private final SpeechBackground background = new SpeechBackground();
    private boolean quietStart;
    private boolean weakInput;
    private boolean filtered;
    private double x1, x2, y1, y2;
    private double u1, u2, v1, v2;
    private int first = -1;
    private int last;
    private int activeFrames;
    private int speechThresholdAt;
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
            if (filtered) removeHum(processed);
            long power = powerAt(processed);
            if (processed < CALIBRATION_FRAMES * FRAME) {
                calibration[processed / FRAME] = power;
                if (processed + FRAME == CALIBRATION_FRAMES * FRAME) {
                    if (!filtered && steadyHum()) {
                        // Replay the buffered onset through the very same filter as subsequent frames.
                        filtered = true;
                        processed = last = activeFrames = 0;
                        first = -1;
                        continue;
                    }
                    calibrate();
                }
            }
            if (processed >= CALIBRATION_FRAMES * FRAME && processed % (4 * FRAME) == 0) {
                // A fan can start halfway through the command or after a quiet
                // calibration. Only re-estimate the floor on stationary audio.
                boolean measured = background.measure(audio, processed + FRAME, gate);
                if (measured && background.quietRoom) {
                    // Recover from a zero-filled startup or a fan switching
                    // off. Do not change gain in the middle of a command.
                    if (!hasSpeech()) calibrateQuiet(background.floor);
                    else {
                        quietStart = true;
                        gate = SOFT_POWER;
                    }
                } else if (measured) {
                    if (background.hum && !filtered) {
                        int start = processed + FRAME - SpeechBackground.WINDOW;
                        for (int i = start; i <= processed; i += FRAME) removeHum(i);
                        filtered = true;
                        power = powerAt(processed);
                        gate = Math.max(QUIET_POWER, background.afterFilter(audio, start));
                    } else {
                        gate = Math.max(QUIET_POWER, background.floor);
                    }
                    quietStart = background.floor == 0;
                    // Preserve a turn that qualified before this stationary
                    // window, even when a fan starts immediately after a word.
                    int onset = processed + FRAME - SpeechBackground.WINDOW;
                    if (!hasSpeech() || speechThresholdAt > onset) {
                        // Keep a brief word (e.g. a negation) from before the
                        // noise onset for both decoders, but require fresh
                        // speech before allowing either of them to run.
                        if (first >= onset - 4 * FRAME) first = -1;
                        last = activeFrames = 0;
                    }
                }
            }
            // A soft correction still invalidates a tentative command. Do not
            // lower the onset threshold for microphone zeros or unmeasured noise.
            if (quietStart && hasSpeech()) gate = Math.min(gate, SOFT_POWER);
            if (power >= gate && (hasSpeech() || sustained(processed, power))) {
                if (first < 0) first = processed;
                activeFrames++;
                last = processed + FRAME;
                if (activeFrames == MIN_ACTIVE_FRAMES) speechThresholdAt = last;
            }
            processed += FRAME;
        }
    }

    // Optional VAD may retain a very soft correction missed by the energy
    // gate. It cannot create a command from noise or shorten an existing turn.
    void extendVoice(int sample) {
        if (!clipped && hasSpeech() && sample > last && sample <= length) last = sample;
    }

    private long powerAt(int start) {
        long power = 0;
        for (int i = start; i < start + FRAME; i++) power += audio[i] * audio[i];
        return power;
    }

    // A brief click can dominate an entire 10 ms frame. Exclude isolated
    // impulses from the onset count only. Keep every sample for decoding,
    // and let even short corrections invalidate an existing hypothesis.
    private boolean sustained(int start, long power) {
        long strongest = 0, second = 0;
        for (int block = start; block < start + FRAME; block += FRAME / 8) {
            long energy = 0;
            for (int i = block; i < block + FRAME / 8; i++) energy += audio[i] * audio[i];
            if (energy > strongest) {
                second = strongest;
                strongest = energy;
            } else if (energy > second) second = energy;
        }
        return (strongest + second) * 8 < power * 7;
    }

    // Only enable rumble removal for a steady, low-frequency AC signal. A loud
    // onset, DC bias, white noise or digital zeros must not switch the filter on.
    private boolean steadyHum() {
        long min = Long.MAX_VALUE, max = 0, energy = 0, difference = 0;
        for (long power : calibration) {
            min = Math.min(min, power);
            max = Math.max(max, power);
            energy += power;
        }
        if (min < QUIET_POWER || max > 2 * min || max > 1400L * 1400 * FRAME) return false;
        int crossings = 0;
        for (int i = 1; i < CALIBRATION_FRAMES * FRAME; i++) {
            long delta = audio[i] - audio[i - 1];
            difference += delta * delta;
            if ((audio[i - 1] < 0) != (audio[i] < 0)) crossings++;
        }
        return crossings >= 10 && crossings <= 96 && difference * 64 < energy;
    }

    // Two cascaded 150 Hz Butterworth high-pass sections at 16 kHz. Keep state
    // across reads to avoid a transient at every AudioRecord boundary.
    private void removeHum(int start) {
        for (int i = start; i < start + FRAME; i++) {
            double x = audio[i];
            double y = 0.95920315 * (x - 2*x1 + x2) + 1.91674122*y1 - 0.92007144*y2;
            x2 = x1;
            x1 = x;
            y2 = y1;
            y1 = y;
            double v = 0.95920315 * (y - 2*u1 + u2) + 1.91674122*v1 - 0.92007144*v2;
            u2 = u1;
            u1 = y;
            v2 = v1;
            v1 = v;
            audio[i] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(v)));
        }
    }

    private void calibrate() {
        // The recorder may start with one empty frame or a mechanical click.
        // Ignore those extrema when taking the initial noise estimate.
        Arrays.sort(calibration);
        long low = calibration[1];
        long high = calibration[CALIBRATION_FRAMES - 2];
        quietStart = high <= 40L * 40 * FRAME;
        if (quietStart && low > 4L * 4 * FRAME) {
            calibrateQuiet(high);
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

    private void calibrateQuiet(long high) {
        quietStart = true;
        gate = Math.min(SOFT_POWER, Math.max(30L * 30 * FRAME, 16 * high));
        weakInput = gate < SOFT_POWER;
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
        return activeFrames >= MIN_ACTIVE_FRAMES;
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
        quietStart = weakInput = filtered = false;
        background.reset();
        x1 = x2 = y1 = y2 = u1 = u2 = v1 = v2 = 0;
        Arrays.fill(calibration, 0);
        first = -1;
        processed = last = activeFrames = 0;
        speechThresholdAt = 0;
    }

    // A revision identifies the end of actual speech, independent of trailing silence.
    // Any later audible frame immediately invalidates a speculative result.
    int revision() { return last; }

    boolean canDecode() {
        return !clipped && hasSpeech() && length - last >= 28 * FRAME;
    }

    // Fixed gain per utterance, applied only to decoder copies. No pumping or
    // clipping and no amplification of samples used for voice detection.
    private int decoderGain() {
        if (!weakInput) return 1;
        int peak = 0;
        for (int i = Math.max(0, first - 24 * FRAME); i < Math.min(length, last + 28 * FRAME); i++)
            peak = Math.max(peak, Math.abs((int) audio[i]));
        return peak == 0 ? 1 : Math.max(1, Math.min(32, 12000 / peak));
    }

    // Keep a little more room for the first consonant
    // only when a noisy start has given way to quiet, low-level input.
    private int commandLeadFrames(int gain) {
        if (gain <= 1 || first < (CALIBRATION_FRAMES + 14) * FRAME) return 7;
        for (int i = first - 14 * FRAME; i < first; i += FRAME) {
            if (powerAt(i) >= 40L * 40 * FRAME) return 7;
        }
        long[] startPower = new long[CALIBRATION_FRAMES];
        for (int i = 0; i < startPower.length; i++) startPower[i] = powerAt(i * FRAME);
        Arrays.sort(startPower);
        long low = startPower[1], high = startPower[CALIBRATION_FRAMES - 2];
        return low >= QUIET_POWER && high <= 400L * 400 * FRAME && high <= 2 * low ? 14 : 7;
    }

    float[] commandWaveform() {
        int gain = decoderGain();
        return waveform(commandLeadFrames(gain), gain);
    }

    float[] waveform() {
        return waveform(7, decoderGain());
    }

    private float[] waveform(int leadFrames, int gain) {
        int start = Math.max(0, first - leadFrames * FRAME);
        int end = Math.min(length, last + 16 * FRAME);
        float[] waveform = new float[end - start];
        for (int i = start; i < end; i++) waveform[i - start] = audio[i] * gain / 32768f;
        return waveform;
    }

    short[] checkAudio() {
        int start = Math.max(0, first - 24 * FRAME);
        int end = Math.min(length, last + 28 * FRAME);
        short[] copy = Arrays.copyOfRange(audio, start, end);
        int gain = decoderGain();
        if (gain > 1) for (int i = 0; i < copy.length; i++) copy[i] *= gain;
        return copy;
    }
}

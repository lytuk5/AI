package vn.jovi.assistant;

import java.util.Arrays;

/**
 * Short, local wake segments. Skip idle microphone noise, retain consonants before
 * onset and bring quiet microphones into the acoustic model's amplitude range.
 * An unlocked name check may retain up to four seconds locally. Only an
 * opted-in question can retain the longer segment or extract a suffix.
 */
final class WakeAudio {
    static final int RATE = 16_000;
    static final int MAX_READ = RATE / 10;
    static final int MIN_ONSET_RMS = 18;
    private static final int FRAME = RATE / 100;
    private static final int LEAD = 30 * FRAME;
    private static final int ONSET = 28 * FRAME;
    private static final int LIMIT = 12 * RATE;
    // A short click may start a segment. Hold the onset locally until enough
    // speech arrives or a complete pause confirms there is nothing to decode.
    private static final int MAX_ONSET = 125 * FRAME;
    private final short[] block = new short[LEAD + MAX_ONSET + MAX_READ];
    private final short[] question;
    private final short[] call;
    static final int CALL_LIMIT = 4 * RATE;
    private int pending = LEAD + FRAME;
    private int emitted;
    private int quiet;
    private int active;
    private int frameSamples;
    private long power;
    private double noise = 8;
    private int floorFrames;
    private int loudWindows;
    private double sustainedFloor;
    private double floor = Short.MAX_VALUE;
    private double previousFloor = 8;
    private double gain = 48;
    private boolean started;

    WakeAudio(boolean allowQuestion) {
        this(allowQuestion, false);
    }

    WakeAudio(boolean allowQuestion, boolean verifyShortCall) {
        question = allowQuestion ? new short[LIMIT] : null;
        call = allowQuestion ? question : verifyShortCall ? new short[CALL_LIMIT] : null;
    }

    // Assess 10 ms at a time, even when AudioRecord returns a partial buffer.
    private int level(short[] pcm, int count) {
        int first = -FRAME;
        for (int i = 0; i < count; i++) {
            power += (long) pcm[i] * pcm[i];
            if (++frameSamples != FRAME) continue;
            double rms = Math.sqrt(power / (double) FRAME);
            // The usual cap protects a soft opening syllable. A fan or engine
            // above that cap would otherwise pin the decoder on indefinitely.
            // Require two seconds of sustained energy before raising the cap.
            double ceiling = sustainedFloor == 0 ? 180 : Math.min(2400, 80 + sustainedFloor * 1.4);
            double threshold = Math.max(MIN_ONSET_RMS, Math.min(ceiling, noise * 2.7));
            if (rms >= threshold) {
                if (!started) first = i + 1 - FRAME;
                started = true;
                active += FRAME;
                quiet = 0;
            } else {
                if (started) quiet += FRAME;
            }
            // Estimate stationary room noise from the lowest energy over
            // two half-seconds. An isolated loud syllable cannot raise it.
            floor = Math.min(floor, rms);
            if (++floorFrames == 50) {
                loudWindows = floor >= 75 ? Math.min(4, loudWindows + 1) : 0;
                noise = Math.min(floor, previousFloor);
                // Once calibrated, speech itself must not raise the cap and
                // turn the middle of a longer question into a false pause.
                if (loudWindows < 4) sustainedFloor = 0;
                else if (!started || sustainedFloor == 0) sustainedFloor = noise;
                else sustainedFloor = Math.min(sustainedFloor, noise);
                previousFloor = floor;
                floor = Short.MAX_VALUE;
                floorFrames = 0;
            }
            power = frameSamples = 0;
        }
        return first;
    }

    // Each nonempty block goes to both wake decoders, once, in the same time base.
    int append(short[] pcm, int count) {
        if (count <= 0 || count > MAX_READ || count > pcm.length) throw new IllegalArgumentException();
        boolean idle = !started;
        int first = level(pcm, count);
        if (!started) {
            System.arraycopy(block, count, block, 0, pending - count);
            System.arraycopy(pcm, 0, block, pending - count, count);
            return 0;
        }
        System.arraycopy(pcm, 0, block, pending, count);
        pending += count;
        if (idle) {
            // Align the very first Vosk frame to the same onset even if the
            // recording driver returns 16 ms, 100 ms or irregular chunks.
            int skip = FRAME + first;
            pending -= skip;
            System.arraycopy(block, skip, block, 0, pending);
        }
        if (emitted == 0) {
            if (pending < LEAD + ONSET) return 0;
            if (!hasSpeech() && !paused() && pending < LEAD + MAX_ONSET) return 0;
        }
        // Lock the initial gain. A louder following syllable can lower it to
        // prevent clipping, but intervening pauses cannot pump room noise up.
        int peak = 0;
        for (int i = 0; i < pending; i++) peak = Math.max(peak, Math.abs((int) block[i]));
        if (peak > 0) gain = Math.min(gain, Math.max(1, 24000.0 / peak));
        if (gain > 1) {
            for (int i = 0; i < pending; i++) block[i] = (short) Math.round(block[i] * gain);
        }
        int size = pending;
        pending = 0;
        if (call != null && emitted + size <= call.length) {
            System.arraycopy(block, 0, call, emitted, size);
        } else if (call != null && emitted <= call.length) {
            Arrays.fill(call, (short) 0);
        }
        emitted += size;
        return size;
    }

    short[] block() { return block; }

    boolean expired() { return emitted >= LIMIT; }

    boolean discardBeforeDecode() {
        return expired() || (!hasSpeech() && ended(false));
    }

    boolean inPhrase() { return started; }

    private boolean paused() {
        return quiet >= (question == null ? 72 : 110) * FRAME;
    }

    // Wait for the whole vocative. A longer gap is allowed before finalizing
    // a possible follow-on question. Never dispatch on partial Vosk text.
    boolean ended(boolean nativeEndpoint) {
        if (emitted == 0) return false;
        // Restricted wake grammars can declare an endpoint in the middle
        // of an unfamiliar sentence. Require a real pause for a question.
        return paused() || (question == null && nativeEndpoint);
    }

    boolean hasSpeech() { return active >= 12 * FRAME; }

    // Borrow the in-memory segment synchronously for one local verification.
    // No copy escapes this capture. reset() erases it after either outcome.
    short[] verificationBuffer() {
        return question != null && ended(false) && !expired() && hasSpeech()
                && emitted <= 9 * RATE ? question : null;
    }

    short[] callBuffer() {
        // The wake-only Vosk endpoint can fire after 550 ms, before the
        // 720 ms energy endpoint. Require actual trailing silence in both cases.
        return call != null && quiet >= 42 * FRAME && hasSpeech() && emitted <= CALL_LIMIT
                && active >= 22 * FRAME ? call : null;
    }

    int verificationSamples() { return emitted; }

    short[] questionAfter(double endSeconds) {
        if (question == null || !ended(false) || expired()
                || !Double.isFinite(endSeconds) || endSeconds <= 0
                || endSeconds >= (double) emitted / RATE || !hasSpeech()) return null;
        int start = (int) Math.round(endSeconds * RATE);
        if (emitted - quiet - start < 18 * FRAME) return null;
        // Protect the first consonant against small Vosk timestamp differences.
        return Arrays.copyOfRange(question, Math.max(0, start - 4 * FRAME), emitted);
    }

    void reset() {
        // A twelve-second non-ending segment can signal a change in room
        // acoustics. Let the next segment establish a new floor.
        if (expired()) {
            loudWindows = 0;
            sustainedFloor = 0;
        }
        Arrays.fill(block, (short) 0);
        if (call != null) Arrays.fill(call, 0, Math.min(emitted, call.length), (short) 0);
        emitted = quiet = active = frameSamples = 0;
        power = 0;
        pending = LEAD + FRAME;
        gain = 48;
        started = false;
    }
}

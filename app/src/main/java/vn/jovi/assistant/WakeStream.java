package vn.jovi.assistant;

/** A muted microphone may deliver endless zero PCM buffers instead of reporting an error. */
final class WakeStream {
    enum Frame { DECODE, SILENT, RETRY }
    private final int zeroLimit;
    private int zeroSamples;
    private int retries;
    private int noSignalSamples;
    private int ditherSamples;
    private boolean noSignal;

    boolean missingInput() { return noSignal; }
    private boolean heardAudio;
    private int emptyStarts;
    private boolean wasSilenced;
    private boolean speechSource;
    private final int rate;
    private final short[] history;
    private int cursor;
    private int filled;
    private int repeated;
    private int repeatedBinary;
    private int repeatedStarts;

    boolean useSpeechSource() { return speechSource; }

    WakeStream(int sampleRate) {
        this(sampleRate, false);
    }

    WakeStream(int sampleRate, boolean preferSpeech) {
        speechSource = preferSpeech;
        rate = sampleRate;
        history = new short[rate * 512 / 1000];
        zeroLimit = 4 * rate;
    }

    static boolean stalled(long lastRead, long now) {
        return now - lastRead >= 4000;
    }

    void failedCapture() {
        speechSource = !speechSource;
        noSignal = true;
    }

    void clearHistory() {
        java.util.Arrays.fill(history, (short) 0);
        cursor = filled = repeated = repeatedBinary = 0;
    }

    void newCapture() {
        clearHistory();
        zeroSamples = 0;
        heardAudio = false;
        noSignalSamples = ditherSamples = 0;
    }

    // A disconnected virtual/USB route may loop an old, loud PCM packet
    // forever. Require bit-for-bit repetition, never infer a fault from volume.
    private boolean frozen(short[] audio, int count) {
        // Check 500 ms and 512 ms lags. Both decimal and power-of-two
        // packet sizes occur, and recorder reads can split either arbitrarily.
        int half = rate / 2;
        for (int i = 0; i < count; i++) {
            int prior = cursor - half;
            if (prior < 0) prior += history.length;
            if (filled >= half && history[prior] == audio[i]) repeated++;
            else repeated = 0;
            if (filled == history.length && history[cursor] == audio[i]) repeatedBinary++;
            else repeatedBinary = 0;
            history[cursor++] = audio[i];
            if (cursor == history.length) cursor = 0;
            if (filled < history.length) filled++;
        }
        if (Math.max(repeated, repeatedBinary) < (rate * 2 << repeatedStarts)) return false;
        repeatedStarts = Math.min(4, repeatedStarts + 1);
        return true;
    }

    Frame accept(short[] audio, int count) {
        return accept(audio, count, true);
    }

    // Distinguish an actual stream of zeros from low-level sound. Some
    // devices deliver brief startup dither before the input stalls, even
    // while Android reports the recorder is running and not silenced.
    Frame accept(short[] audio, int count, boolean silencedBySystem) {
        int peak = 0;
        for (int i = 0; i < count; i++) {
            peak = Math.max(peak, Math.abs((int) audio[i]));
        }
        // A working noise gate can emit the same very quiet comfort noise
        // indefinitely. Reopening on it loses the start of a real wake word.
        // Exact zeros, disconnected dither and system mute have separate checks.
        if (peak >= WakeAudio.MIN_ONSET_RMS && !silencedBySystem) {
            if (frozen(audio, count)) {
                failedCapture();
                return Frame.RETRY;
            }
        } else if (filled > 0) {
            clearHistory();
        }
        // A disconnected route may still deliver dither with short spikes. Never
        // use this estimate to discard samples, even at the quietest levels.
        boolean noiseOnly = MicSignal.noiseOnly(audio, count);
        if (silencedBySystem || noiseOnly) {
            noSignalSamples = Math.min(2 * zeroLimit, noSignalSamples + count);
            if (noSignalSamples >= zeroLimit) noSignal = true;
        } else {
            noSignalSamples = 0;
            noSignal = false;
        }
        // Only retry sustained dither. Occasional quiet samples between gaps
        // must keep an otherwise healthy recorder open.
        ditherSamples = peak > 0 && noiseOnly && !silencedBySystem
                ? Math.min(2 * zeroLimit, ditherSamples + count) : 0;
        if (peak != 0) {
            heardAudio = true;
            zeroSamples = retries = 0;
            if (emptyStarts < 2 && ditherSamples >= (zeroLimit << emptyStarts)) {
                emptyStarts++;
                speechSource = !speechSource;
                return Frame.RETRY;
            }
            if (peak >= 120) emptyStarts = 0;
            return Frame.DECODE;
        }
        if (wasSilenced != silencedBySystem) {
            zeroSamples = 0;
            wasSilenced = silencedBySystem;
        }
        if (silencedBySystem) {
            if (retries < 3 && (zeroSamples += count) >= zeroLimit) {
                retries++;
                return Frame.RETRY;
            }
        } else {
            // Exact zeros, not a VAD cutoff. Feed the entire trailing silence
            // to Vosk before recovering. Back off even across noisy starts.
            zeroSamples += count;
            if (zeroSamples >= (zeroLimit << emptyStarts)) {
                emptyStarts = Math.min(4, emptyStarts + 1);
                speechSource = !speechSource;
                return Frame.RETRY;
            }
        }
        return heardAudio ? Frame.DECODE : Frame.SILENT;
    }
}

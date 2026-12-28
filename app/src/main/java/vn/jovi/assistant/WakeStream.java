package vn.jovi.assistant;

/** A muted microphone may deliver endless zero PCM buffers instead of reporting an error. */
final class WakeStream {
    enum Frame { DECODE, SILENT, RETRY }
    private final int zeroLimit;
    private int zeroSamples;
    private int retries;
    private boolean heardAudio;

    WakeStream(int sampleRate) {
        zeroLimit = 4 * sampleRate;
    }

    static boolean stalled(long lastRead, long now) {
        return now - lastRead >= 4000;
    }

    void newCapture() {
        zeroSamples = 0;
        heardAudio = false;
    }

    Frame accept(short[] audio, int count) {
        for (int i = 0; i < count; i++) {
            if (audio[i] != 0) {
                heardAudio = true;
                zeroSamples = retries = 0;
                return Frame.DECODE;
            }
        }
        if (retries < 3) {
            zeroSamples += count;
            if (zeroSamples >= zeroLimit) {
                retries++;
                return Frame.RETRY;
            }
        }
        // Vosk needs trailing silence for endpoint detection, even after a short wake phrase.
        return heardAudio ? Frame.DECODE : Frame.SILENT;
    }
}

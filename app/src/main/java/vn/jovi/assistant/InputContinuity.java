package vn.jovi.assistant;

/** Only classify a completely empty turn, never use a low level to finish a command. */
final class InputContinuity {
    private int length;
    private boolean signal;

    // No data is different from delivered quiet samples. A broken route must
    // abort the turn before a delayed buffer can complete a truncated request.
    static boolean stalled(long lastRead, long now) {
        return now - lastRead >= 1500;
    }

    void observe(short[] samples, int count) {
        if (signal) return;
        length += count;
        for (int i = 0; i < count; i++) {
            if (samples[i] < -2 || samples[i] > 2) {
                signal = true;
                break;
            }
        }
    }

    boolean emptyStream() { return !signal && length >= 2 * VietnameseSpeech.RATE; }
}

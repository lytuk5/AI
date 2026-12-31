package vn.jovi.assistant;

/**
 * Check the level of a PCM block without keeping any audio. Some muted routes
 * add 16-bit dither and occasional larger ticks that defeat a peak-only check.
 * This is a status indicator. Never discard voice samples based on this test.
 */
final class MicSignal {
    private MicSignal() { }

    static boolean noiseOnly(short[] samples, int count) {
        // At or below two RMS counts and four peak counts,
        // isolated quantization spikes are not evidence of a working route.
        long energy = 0;
        long limit = 4L * count;
        for (int i = 0; i < count; i++) {
            int v = samples[i];
            if (v > 4 || v < -4) return false;
            energy += v * v;
            if (energy > limit) return false;
        }
        return true;
    }
}

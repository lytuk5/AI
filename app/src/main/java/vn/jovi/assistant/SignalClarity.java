package vn.jovi.assistant;

import java.util.Arrays;

/** Conditions a private 16 kHz copy for Zipformer. No state, microphone access or text rules. */
final class SignalClarity {
    private static final int FRAME = 160; // 10 ms at 16 kHz
    private static final int LEAD = FRAME * 3;
    private static final double MIN_FLOOR = 35.0 / 32768;

    private SignalClarity() {}

    /**
     * Returns the input or an expanded copy. Consumes the private input, wiping it if replaced.
     * Do not pass the microphone buffer or the independent verifier's copy.
     */
    static float[] enhance(float[] input) {
        // Avoid changing very short sounds or retaining extra memory for long-form speech.
        if (input == null || input.length < 8000 || input.length > 16000 * 10) return input;
        int frames = input.length / FRAME;
        double[] energy = new double[frames];
        for (int i = 0; i < frames; i++) {
            double sum = 0;
            for (int j = i * FRAME; j < (i + 1) * FRAME; j++) {
                double x = input[j];
                if (!(x >= -1 && x <= 1)) return input;
                sum += x * x;
            }
            energy[i] = sum / FRAME;
        }
        double[] ordered = energy.clone();
        Arrays.sort(ordered);
        double floor = ordered[frames / 10];
        double loud = ordered[frames * 95 / 100];
        // A broadband floor with a 6-30 dB speech contrast. Skip silence, flat noise and clean speech.
        if (floor < MIN_FLOOR * MIN_FLOOR || loud < 4 * floor || loud > 1000 * floor) return input;

        // Noise-only frames cross zero often under hiss. Leave fan hum and voiced sounds alone.
        int quiet = 0;
        int changes = 0;
        for (int i = 0; i < frames; i++) {
            if (energy[i] > ordered[frames / 5]) continue;
            quiet++;
            for (int j = i * FRAME + 1; j < (i + 1) * FRAME; j++) {
                if ((input[j] > 0) != (input[j - 1] > 0)) changes++;
            }
        }
        if (changes < 0.32 * quiet * (FRAME - 1)) return input;

        float[] out;
        if (loud < 63 * floor) {
            // With strong hiss, supply a short quiet lead-in for the encoder's first windows.
            out = new float[input.length + LEAD];
            System.arraycopy(input, 0, out, LEAD, input.length);
        } else {
            // Linear interpolation mildly attenuates high frequencies and gives quiet consonants
            // more frames. Expand by 20/19 without cropping the beginning or end of the request.
            int size = (input.length * 20 + 18) / 19;
            out = new float[size];
            for (int i = 0; i < size; i++) {
                int pos = i * 19;
                int left = pos / 20;
                int right = Math.min(left + 1, input.length - 1);
                out[i] = (float) (input[left] + (pos % 20) * 0.05 * ((double) input[right] - input[left]));
            }
            out[size - 1] = input[input.length - 1];
        }
        Arrays.fill(input, 0f);
        return out;
    }
}

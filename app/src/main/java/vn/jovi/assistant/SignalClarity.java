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
            // Give weak, rapidly changing syllables more time in the command decoder.
            // Keep the normal 20/19 interpolation and arithmetic for steadier speech.
            boolean fast = fastEnvelope(energy, floor, loud);
            int width = fast ? 6 : 20;
            int step = width - 1;
            int size = (input.length * width + step - 1) / step;
            out = new float[size];
            for (int i = 0; i < size; i++) {
                int pos = i * step;
                int left = pos / width;
                int right = Math.min(left + 1, input.length - 1);
                double weight = (pos % width) * (1.0 / width);
                out[i] = (float) (input[left] + weight * ((double) input[right] - input[left]));
            }
            out[size - 1] = input[input.length - 1];
        }
        Arrays.fill(input, 0f);
        return out;
    }

    // Normalized envelope variation over 10 and 30 ms. This is a proxy for rapid
    // syllables, not a pitch estimate. Only consulted after the hiss and SNR gates.
    private static boolean fastEnvelope(double[] energy, double floor, double loud) {
        double span = Math.log(loud / floor);
        double previous = 0, immediate = 0, delayed = 0;
        for (int i = 0; i < energy.length; i++) {
            double level = Math.min(loud, Math.max(floor, energy[i]));
            double amplitude = Math.sqrt((level - floor) / (loud - floor));
            if (i > 0) immediate += Math.abs(amplitude - previous);
            previous = amplitude;
            energy[i] = Math.log(level / floor) / span;
            if (i >= 3) delayed += Math.abs(energy[i] - energy[i - 3]);
        }
        delayed /= energy.length - 3;
        immediate /= energy.length - 1;
        return delayed >= 0.235 || (delayed >= 0.195 && immediate >= 0.09);
    }
}

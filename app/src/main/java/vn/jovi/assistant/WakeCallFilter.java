package vn.jovi.assistant;

/**
 * One optional local retry on an already rejected, completed call.
 * Estimate the noise from the trailing pause. Suppress stationary noise
 * with a short-time Wiener gain and normalize weak voices without clipping.
 * Never run this continuously or on an accepted command.
 */
final class WakeCallFilter {
    private static final int SIZE = 512;
    private static final int HOP = SIZE / 2;
    private static final double[] WINDOW = new double[SIZE];
    private static final double[] COS = new double[HOP];
    private static final double[] SIN = new double[HOP];

    static {
        for (int i = 0; i < SIZE; i++) WINDOW[i] = Math.sin(Math.PI * (i + .5) / SIZE);
        for (int i = 0; i < HOP; i++) {
            COS[i] = Math.cos(2 * Math.PI * i / SIZE);
            SIN[i] = Math.sin(2 * Math.PI * i / SIZE);
        }
    }

    private WakeCallFilter() {}

    static boolean enhance(short[] pcm, int length) {
        if (length < WakeAudio.RATE || length > WakeAudio.CALL_LIMIT || length > pcm.length)
            return false;
        int peak = 0;
        for (int i = 0; i < length; i++) peak = Math.max(peak, Math.abs((int) pcm[i]));
        if (peak < 256) return false;
        // A previously gated tail is silent. Use the first 80 ms of
        // pre-roll as an alternative noise reference when available.
        int span = 5 * HOP;
        int offset = length - 2 * span;
        double noise = rms(pcm, offset, span);
        double lead = rms(pcm, 0, span);
        if (noise < 2 && lead > noise && lead < peak * .09) {
            noise = lead;
            offset = 0;
        }
        if (noise >= peak * .14) return false;
        boolean weak = peak < 16500;
        if (!weak && noise < peak * .003) return false;
        if (noise >= peak * .003) denoise(pcm, length, offset, span);
        int next = 0;
        for (int i = 0; i < length; i++) next = Math.max(next, Math.abs((int) pcm[i]));
        if (next > 0 && next < 24000) {
            double gain = Math.min(8, 24000.0 / next);
            for (int i = 0; i < length; i++) pcm[i] = (short) Math.round(pcm[i] * gain);
        }
        return true;
    }

    private static double rms(short[] pcm, int offset, int n) {
        long sum = 0;
        for (int i = offset; i < offset + n; i++) sum += (long) pcm[i] * pcm[i];
        return Math.sqrt(sum / (double) n);
    }

    private static void denoise(short[] pcm, int length, int offset, int span) {
        double[] real = new double[SIZE], imag = new double[SIZE];
        double[] noise = new double[SIZE], overlap = new double[HOP];
        int frames = 0;
        try {
            for (int pos = offset; pos + SIZE <= offset + span; pos += HOP) {
                analyze(pcm, pos, length, real, imag);
                for (int k = 0; k < SIZE; k++) noise[k] += real[k] * real[k] + imag[k] * imag[k];
                frames++;
            }
            for (int pos = -HOP; pos < length; pos += HOP) {
                analyze(pcm, pos, length, real, imag);
                for (int k = 0; k < SIZE; k++) {
                    double power = real[k] * real[k] + imag[k] * imag[k];
                    double gain = Math.max(.07, 1 - 2.5 * noise[k] / (frames * power + 1));
                    real[k] *= gain;
                    imag[k] *= gain;
                }
                transform(real, imag, true);
                for (int i = 0; i < HOP; i++) {
                    double sample = overlap[i] + real[i] * WINDOW[i] / SIZE;
                    if (pos >= 0 && pos + i < length) {
                        pcm[pos + i] = (short) Math.max(-32768, Math.min(32767, Math.round(sample)));
                    }
                    overlap[i] = real[i + HOP] * WINDOW[i + HOP] / SIZE;
                }
            }
        } finally {
            java.util.Arrays.fill(real, 0);
            java.util.Arrays.fill(imag, 0);
            java.util.Arrays.fill(noise, 0);
            java.util.Arrays.fill(overlap, 0);
        }
    }

    private static void analyze(short[] pcm, int pos, int length, double[] real, double[] imag) {
        for (int i = 0; i < SIZE; i++) {
            int j = pos + i;
            real[i] = j < 0 || j >= length ? 0 : pcm[j] * WINDOW[i];
            imag[i] = 0;
        }
        transform(real, imag, false);
    }

    // In-place radix-2 FFT. Scale by SIZE during overlap-add.
    private static void transform(double[] re, double[] im, boolean inverse) {
        for (int i = 0; i < SIZE; i++) {
            int j = Integer.reverse(i) >>> (32 - Integer.numberOfTrailingZeros(SIZE));
            if (j <= i) continue;
            double r = re[i], v = im[i];
            re[i] = re[j];
            im[i] = im[j];
            re[j] = r;
            im[j] = v;
        }
        for (int step = 1; step < SIZE; step *= 2) {
            for (int base = 0; base < SIZE; base += 2 * step) {
                for (int i = 0; i < step; i++) {
                    int k = i * HOP / step, a = base + i, b = a + step;
                    double c = COS[k], s = inverse ? SIN[k] : -SIN[k];
                    double r = c * re[b] - s * im[b];
                    double v = s * re[b] + c * im[b];
                    re[b] = re[a] - r;
                    im[b] = im[a] - v;
                    re[a] += r;
                    im[a] += v;
                }
            }
        }
    }
}

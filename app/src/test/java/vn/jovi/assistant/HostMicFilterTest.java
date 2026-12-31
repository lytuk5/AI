package vn.jovi.assistant;

import java.util.Arrays;
import org.junit.Test;

import static org.junit.Assert.*;

public class HostMicFilterTest {
    private static short[] audio() {
        short[] input = new short[40000];
        for (int i = 0; i < input.length; i++) {
            double t = i * 2 * Math.PI / 16000;
            double floor = 450 * Math.sin(55 * t) + 145 * Math.sin(800 * t);
            double speech = (i >= 20000 && i < 26400) ? 1250 * Math.sin(420 * t) : 0;
            input[i] = (short) Math.round(floor + speech);
        }
        return input;
    }

    private static double rms(short[] data, int a, int b) {
        double power = 0;
        for (int i = a; i < b; i++) power += data[i] * data[i];
        return Math.sqrt(power / (b - a));
    }

    @Test public void attenuatesNoiseWithoutCuttingOffTheFirstSyllable() {
        short[] pcm = audio();
        new HostMicFilter().process(pcm, 0, pcm.length);
        assertTrue(rms(pcm, 14000, 19000) < WakeAudio.MIN_ONSET_RMS);
        assertTrue(rms(pcm, 20500, 20800) > 60);
        assertTrue(rms(pcm, 20800, 21120) > 700);
        assertTrue(rms(pcm, 32000, 38000) < WakeAudio.MIN_ONSET_RMS);
    }

    @Test public void independentOfReadSizesAndOffsets() {
        short[] data = audio();
        short[] split = data.clone();
        new HostMicFilter().process(data, 0, data.length);
        HostMicFilter filter = new HostMicFilter();
        for (int i = 0; i < split.length; i += 127)
            filter.process(split, i, Math.min(127, split.length - i));
        assertArrayEquals(data, split);
    }

    @Test public void resetClearsDelayedSamplesAndFilterHistory() {
        HostMicFilter filter = new HostMicFilter();
        short[] pcm = audio();
        filter.process(pcm, 0, 23171);
        filter.reset();
        Arrays.fill(pcm, (short) 0);
        filter.process(pcm, 0, pcm.length);
        assertArrayEquals(new short[pcm.length], pcm);
        assertTrue(MicSignal.noiseOnly(pcm, pcm.length));
    }

    @Test public void unchangedRoomCannotSimulateAMissingMic() {
        short[] pcm = audio();
        new HostMicFilter().process(pcm, 0, pcm.length);
        assertFalse(MicSignal.noiseOnly(Arrays.copyOfRange(pcm, 14000, 15600), 1600));
    }
}

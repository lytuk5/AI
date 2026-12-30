package vn.jovi.assistant;

import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

public final class SileroGuardTest {
    private static final class Probe implements SileroGuard.Engine {
        final List<float[]> frames = new ArrayList<>();
        final float[] scores;
        int released;
        float[] retained;
        Probe(float... scores) { this.scores = scores; }
        @Override public float score(float[] samples) {
            retained = samples;
            frames.add(samples.clone());
            return scores[frames.size() - 1];
        }
        @Override public void release() { released++; }
    }

    @Test public void carriesExactlySixtyFourSamplesBetweenWindows() {
        Probe model = new Probe(.75f, .97f);
        short[] original = new short[1024];
        for (int i = 0; i < original.length; i++) original[i] = (short) (i - 512);
        short[] pcm = original.clone();
        try (var guard = new SileroGuard(model)) {
            assertEquals(1024, guard.append(pcm, pcm.length));
            assertArrayEquals(original, pcm);
            assertEquals(2, model.frames.size());
            for (int pos=0; pos < 2; pos++) {
                float[] f = model.frames.get(pos);
                assertEquals(576, f.length);
                for (int i=0; i < f.length; i++) {
                    int sample = 512 * pos + i - 64;
                    assertEquals(sample < 0 ? 0f : original[sample] / 32768f, f[i], 0f);
                }
            }
        }
        assertEquals(1, model.released);
        assertArrayEquals(new float[576], model.retained, 0f);
    }

    @Test public void framingDoesNotDependOnHowTheMicrophoneSplitsItsReads() {
        for (int size : new int[] {1, 7, 160, 311, 320, 512, 640, 1024, 1600}) {
            var model = new Probe(.55f, .8f, .2f, .7f, .9f, .3f);
            try (var guard = new SileroGuard(model)) {
                short[] data = new short[6 * 512 + 8];
                Arrays.fill(data, Short.MIN_VALUE);
                int last = 0;
                for (int i=0; i<data.length; i+=size) {
                    int n=Math.min(size, data.length-i);
                    int end=guard.append(Arrays.copyOfRange(data,i,i+n), n);
                    assertTrue(end<=i+n);
                    if (end!=0) last=end;
                }
                assertEquals(2560,last);
                assertEquals(6,model.frames.size());
                assertEquals(-1f,model.frames.get(5)[0],0f);
            }
        }
    }

    @Test public void oneWindowCannotDelayTheCommand() {
        var model = new Probe(.2f,.98f,.01f,.97f);
        try (var g = new SileroGuard(model)) {
            assertEquals(0,g.append(new short[2048],2048));
            assertEquals(0,g.append(new short[0],0));
        }
    }

    @Test public void invalidResponseStopsOnlyThisDetector() {
        for (float bad : new float[] {-1f,Float.NaN,Float.POSITIVE_INFINITY,1.2f}) {
            var model = new Probe(.7f,bad);
            try (var g = new SileroGuard(model)) {
                assertEquals(0,g.append(new short[1024],1024));
                assertEquals(0,g.append(new short[512],512));
            }
            assertEquals(1,model.released);
            assertArrayEquals(new float[576],model.retained,0f);
        }
    }

    @Test public void linkageFailureReleasesNativeStateAndCleanupIsIdempotent() {
        int[] released={0};
        var guard = new SileroGuard(new SileroGuard.Engine() {
            public float score(float[] samples) { throw new UnsatisfiedLinkError(); }
            public void release() { ++released[0]; throw new IllegalStateException(); }
        });
        assertEquals(0,guard.append(new short[1024],1024));
        assertEquals(0,guard.append(new short[1024],1024));
        guard.close();
        assertEquals(1,released[0]);
    }

    @Test public void missingModelAndThirtyTwoBitFallBackWithoutDelaying() {
        try (var guard = new SileroGuard(null)) {
            assertEquals(0,guard.append(new short[1600],1600));
        }
    }
}

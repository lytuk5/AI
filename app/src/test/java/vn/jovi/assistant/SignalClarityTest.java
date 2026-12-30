package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Random;
import java.util.Arrays;

public class SignalClarityTest {
    @Test public void noChangeOnSilenceAndShortBuffers() {
        for (int n : new int[] {0, 1, 480, 1600, 16000}) {
            float[] silence = new float[n];
            assertArrayEquals(new float[n], SignalClarity.enhance(silence), 0f);
        }
    }

    @Test public void speechAndNoiseAreBoundedAndTemporaryCopiesErased() {
        var random = new Random(87651);
        int changed = 0;
        for (int noise : new int[]{0, 5, 30, 65, 160, 200, 250, 300, 360, 400, 440, 500, 600, 700, 800, 1200}) {
            float[] speech = new float[32000];
            for(int i=0;i<speech.length;i++){
                double voiced = (i >= 1500 && i < 29800) ? 3000*Math.sin(i * 0.125) : 0;
                speech[i]=(float)((voiced + random.nextInt(2 * noise+1) - noise) / 32768d);
            }
            float[] copy = speech.clone();
            float[] result = SignalClarity.enhance(speech);
            if(result != speech) {
                changed++;
                assertArrayEquals(new float[speech.length], speech, 0f);
            }
            assertArrayEquals(result,SignalClarity.enhance(copy),0f);
            assertTrue(result.length >= 32000 && result.length <= 36900);
            for(float v:result) assertTrue(Float.isFinite(v) && Math.abs(v)<=1f);
        }
        assertTrue(changed>0);
    }

    @Test public void fastWeakBurstsUseLongerInterpolationOnlyWithBroadbandNoise() {
        for (int span : new int[]{3, 30}) {
            float[] data = new float[160 * 120 + 11];
            var random = new Random(1717);
            for (int i = 0; i < data.length; i++) {
                double voice = i / 160 / span % 2 != 0 ? 2300 * Math.sin(0.14 * i) : 0;
                data[i] = (float) ((voice + random.nextInt(321) - 160) / 32768.0);
            }
            float first = data[0], last = data[data.length - 1];
            float[] out = SignalClarity.enhance(data);
            int width = span == 3 ? 6 : 20;
            assertEquals((data.length * width + width - 2) / (width - 1), out.length);
            assertEquals(first, out[0], 0f);
            assertEquals(last, out[out.length - 1], 0f);
            assertArrayEquals(new float[data.length], data, 0f);
            for (float sample : out) assertTrue(Float.isFinite(sample) && Math.abs(sample) <= 1f);
        }
    }
}

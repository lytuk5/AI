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
}

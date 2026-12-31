package vn.jovi.assistant;

import java.util.Arrays;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class WakeCallFilterTest {
    @Test public void ignoresSilenceLongNoiseAndTruncatedBuffers() {
        short[] data = new short[80000];
        assertFalse(WakeCallFilter.enhance(data, 32000));
        Arrays.fill(data, (short) 500);
        assertFalse(WakeCallFilter.enhance(data, 32000));
        assertFalse(WakeCallFilter.enhance(data, 70000));
        assertFalse(WakeCallFilter.enhance(data, 8900));
        assertFalse(WakeCallFilter.enhance(new short[12000], 30000));
    }

    @Test public void correctsWeakVoiceWithoutTouchingNextSegment() {
        short[] data = new short[32000];
        data[16001] = 3600;
        data[16002] = -1800;
        data[31000] = 5600;
        assertTrue(WakeCallFilter.enhance(data, 30000));
        assertEquals(24000, data[16001]);
        assertEquals(-12000, data[16002]);
        assertEquals(5600, data[31000]);
    }

    @Test public void steadyHissIsAttenuatedWhilePitchAndTimingSurvive() {
        short[] data = new short[35610];
        Random random = new Random(72);
        for (int i = 0; i < data.length; i++) {
            data[i] = (short) (random.nextInt(1201) - 600);
            if (i >= 5200 && i < 20500) data[i] += (short) (24000 * Math.sin(i * Math.PI / 16));
        }
        var initial = data.clone();
        assertTrue(WakeCallFilter.enhance(data, 35001));
        long before = 0, after = 0;
        for (int i = 22500; i < 33000; i++) {
            before += (long) initial[i] * initial[i];
            after += (long) data[i] * data[i];
        }
        assertTrue(after * 2 < before);
        for (int i = 6000; i < 19000; i++) assertEquals(initial[i], data[i], 2200);
        for (int i = 35001; i < data.length; i++) assertEquals(initial[i], data[i]);
    }
}

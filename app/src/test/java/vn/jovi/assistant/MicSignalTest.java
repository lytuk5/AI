package vn.jovi.assistant;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;
import static vn.jovi.assistant.WakeStream.Frame.*;

public class MicSignalTest {
    @Test public void ditherSpikesDoNotKeepDisconnectedMicAlive() {
        WakeStream wake = new WakeStream(16000);
        InputContinuity command = new InputContinuity();
        short[] block = new short[320];
        for (int i = 0; i < 200; i++) {
            for (int n = 0; n < block.length; n++) block[n] = (short) ((i+n)%3 - 1);
            block[i] = (short) ((i%2 == 0) ? 3 : -4);
            command.observe(block, block.length);
            assertEquals(i == 199 ? RETRY : DECODE, wake.accept(block, block.length, false));
        }
        assertTrue(wake.missingInput());
        assertTrue(command.emptyStream());
        wake.newCapture();
        block[70] = -9;
        command.observe(block, block.length);
        assertFalse(command.emptyStream());
        assertEquals(DECODE, wake.accept(block, block.length, false));
        assertFalse(wake.missingInput());
    }

    @Test public void ignoresUnusedTailButAcceptsQuietSustainedSoundAndShortReads() {
        short[] frame = {0, 0, 0, -4, Short.MIN_VALUE};
        assertTrue(MicSignal.noiseOnly(frame, 4));
        assertTrue(MicSignal.noiseOnly(frame, 0));
        assertFalse(MicSignal.noiseOnly(frame, 5));
        Arrays.fill(frame,(short)3);
        assertFalse(MicSignal.noiseOnly(frame, 1));
        assertFalse(MicSignal.noiseOnly(frame, frame.length));
        Arrays.fill(frame,(short)-2);
        assertTrue(MicSignal.noiseOnly(frame, frame.length));
    }
}

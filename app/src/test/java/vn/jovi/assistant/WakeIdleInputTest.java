package vn.jovi.assistant;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;
import static vn.jovi.assistant.WakeStream.Frame.*;

public class WakeIdleInputTest {
    private static final int RATE = WakeAudio.RATE;

    @Test public void repeatedQuietIdlePacketDoesNotReopenBeforeTheFirstSyllable() {
        var stream = new WakeStream(RATE);
        var audio = new WakeAudio(false);
        short[] idle = new short[320];
        for (int i = 0; i < idle.length; i++) idle[i] = (short) (i % 17 - 8);
        for (int n = 0; n < 3000; n++) {
            assertEquals(DECODE, stream.accept(idle, idle.length, false));
            assertEquals(0, audio.append(idle, idle.length));
        }
        assertFalse(stream.useSpeechSource());
        assertFalse(stream.missingInput());
        assertFalse(audio.inPhrase());
        Arrays.fill(idle, (short) 400);
        assertEquals(DECODE, stream.accept(idle, idle.length, false));
        audio.append(idle, idle.length);
        assertTrue(audio.inPhrase());
    }

    @Test public void quietPatternDoesNotRejectSpeechOrAccumulateAnOldReplay() {
        var s = new WakeStream(RATE);
        short[] pcm = new short[1600];
        for (int i = 0; i < 30; i++) {
            Arrays.fill(pcm, (short) 300);
            for (int j = 0; j < 24; j++) assertEquals(DECODE, s.accept(pcm, pcm.length, false));
            Arrays.fill(pcm, (short) -17);
            for (int j = 0; j < 30; j++) assertEquals(DECODE, s.accept(pcm, pcm.length, false));
        }
        Arrays.fill(pcm, (short) 300);
        for (int i = 0; i < 24; i++) assertEquals(DECODE, s.accept(pcm, pcm.length, false));
        assertEquals(RETRY, s.accept(pcm, pcm.length, false));
        assertTrue(s.missingInput());
        assertTrue(s.useSpeechSource());
    }

    @Test public void quietRoomDoesNotDisableDetectionOfZeroAndDitherFaults() {
        for (short level : new short[] {0, 1, -2}) {
            var s = new WakeStream(RATE);
            short[] pcm = new short[1600];
            Arrays.fill(pcm, (short) 8);
            for (int i = 0; i < 100; i++) assertEquals(DECODE, s.accept(pcm, pcm.length, false));
            Arrays.fill(pcm, level);
            for (int i = 0; i < 39; i++) assertEquals(DECODE, s.accept(pcm, pcm.length, false));
            assertEquals(RETRY, s.accept(pcm, pcm.length, false));
        }
    }
}

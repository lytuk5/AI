package vn.jovi.assistant;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class WakeVoiceGateTest {
    private static class Score implements SileroGuard.Engine {
        float value;
        boolean closed;
        public float score(float[] samples) { return value; }
        public void release() { closed = true; }
    }

    private static void waveform(short[] pcm, int count) {
        for (int i = 0; i < pcm.length; i++) pcm[i] = (short) ((i & 1) == 0 ? count : -count);
    }

    @Test public void newBackgroundDoesNotStartALongSegmentBeforeAQuietName() {
        var model = new Score();
        var audio = new WakeAudio(true, true);
        short[] pcm = new short[512];
        try (var gate = new WakeVoiceGate(new SileroGuard(model))) {
            for (int i = 0; i < 92; i++) {
                waveform(pcm, i < 32 ? 3 : 55);
                gate.process(pcm, pcm.length);
                assertEquals(0, audio.append(pcm, pcm.length));
                assertFalse(audio.inPhrase());
            }
            for (int i = 0; i < 48; i++) {
                model.value = i >= 3 ? .9f : .1f;
                waveform(pcm, 105);
                gate.process(pcm, pcm.length);
                audio.append(pcm, pcm.length);
                if (i == 6) assertTrue(Math.abs(pcm[300]) > 90);
            }
            assertTrue(audio.inPhrase());
            assertTrue(audio.hasSpeech());
            model.value = .02f;
            for (int i = 0; i < 48; i++) {
                waveform(pcm, 55);
                gate.process(pcm, pcm.length);
                audio.append(pcm, pcm.length);
            }
            assertTrue(audio.ended(false));
            assertNotNull(audio.callBuffer());
        }
        assertTrue(model.closed);
    }

    @Test public void incompleteFramesAreIndependentOfDriverPacketSize() {
        short[] all = new short[24000];
        waveform(all, 35);
        var stream = all.clone();
        try (var a = new WakeVoiceGate(new SileroGuard(new Score()));
             var b = new WakeVoiceGate(new SileroGuard(new Score()))) {
            a.process(all, all.length);
            for (int pos = 0; pos < stream.length; pos += 377) {
                short[] block = Arrays.copyOfRange(stream, pos, Math.min(pos + 377, stream.length));
                b.process(block, block.length);
                System.arraycopy(block, 0, stream, pos, block.length);
            }
            assertArrayEquals(all, stream);
        }
    }

    @Test public void unavailableSpeechModelLeavesPcmUntouched() {
        short[] pcm = new short[1600];
        waveform(pcm, 123);
        var copy = pcm.clone();
        try (var gate = new WakeVoiceGate(new SileroGuard(null))) {
            gate.process(pcm, pcm.length);
            assertArrayEquals(copy, pcm);
        }
    }
}

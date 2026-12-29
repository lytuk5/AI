package vn.jovi.assistant;

import java.util.Arrays;
import java.util.Random;
import org.junit.Test;
import static org.junit.Assert.*;

public class WakeAudioTest {
    private static short[] sound(int peak) {
        short[] pcm = new short[1600];
        for (int i = 0; i < pcm.length; i++) {
            pcm[i] = (short) ((i & 1) == 0 ? peak : -peak);
        }
        return pcm;
    }

    @Test public void skipsIdleDitherWithoutDiscardingQuietOnset() {
        WakeAudio audio = new WakeAudio(false);
        short[] dither = sound(3);
        for (int i = 0; i < 500; i++) assertEquals(0, audio.append(dither, 1600));
        short[] onset = sound(11);
        assertEquals(0, audio.append(onset, 1600));
        short[] voice = sound(140);
        assertEquals(0, audio.append(voice, 1600));
        assertEquals(0, audio.append(voice, 1600));
        assertEquals(9600, audio.append(voice, 1600));
        assertTrue(audio.block()[3200] > 11);
        assertTrue(audio.block()[4800] > 140);
        assertEquals(11, onset[0]);
        assertEquals(140, voice[0]);
        assertTrue(audio.hasSpeech());
        assertNull(audio.questionAfter(0.32));
    }

    @Test public void gainFallsBeforeClippingAndDoesNotRiseDuringPauses() {
        WakeAudio audio = new WakeAudio(false);
        short[] low = sound(100);
        for (int i=0; i<3; i++) audio.append(low, low.length);
        assertTrue(audio.block()[4800] > 100);
        short[] loud = { Short.MIN_VALUE, Short.MAX_VALUE };
        assertEquals(2, audio.append(loud, 2));
        assertEquals(Short.MIN_VALUE, audio.block()[0]);
        assertEquals(Short.MAX_VALUE, audio.block()[1]);
        audio.append(low, low.length);
        assertEquals(100, audio.block()[0]);
    }

    @Test public void arbitraryReadSizesPreserveSequenceAndFinalSilence() {
        var audio = new WakeAudio(true);
        var random = new Random(88);
        short[] samples = new short[16000];
        short[] scratch = new short[1600];
        for (int i = 0; i < samples.length; i++) samples[i] = (short) random.nextInt();
        int sent = 0;
        for (int offset = 0; offset < samples.length;) {
            int length = Math.min(samples.length - offset, random.nextInt(1350) + 240);
            System.arraycopy(samples, offset, scratch, 0, length);
            sent += audio.append(scratch, length);
            offset += length;
        }
        assertEquals(20800, sent);
        for (int i = 0; i < 10; i++) {
            audio.append(sound(0), 1600);
            assertFalse(audio.ended(false));
            assertFalse(audio.ended(true));
        }
        audio.append(sound(0), 1600);
        assertTrue(audio.ended(false));
        short[] question = audio.questionAfter(0.8);
        assertNotNull(question);
        // 300 ms of context plus 500 ms of prefix, less a 40 ms margin.
        assertArrayEquals(Arrays.copyOfRange(samples, 7360, samples.length),
                Arrays.copyOfRange(question, 0, samples.length - 7360));
        audio.reset();
        assertFalse(audio.hasSpeech());
        assertNull(audio.questionAfter(0.8));
        for (short sample : audio.block()) assertEquals(0, sample);
    }

    @Test public void clipsTimeoutAndInvalidOffsetsCannotBecomeCommands() {
        var audio = new WakeAudio(true);
        short[] voice = sound(1000);
        for (int i = 0; i < 10; i++) audio.append(voice, 1600);
        for (double offset : new double[]{-1,0,Double.NaN,Double.POSITIVE_INFINITY,1.2,1.6}) {
            assertNull(audio.questionAfter(offset));
        }
        for (int i = 0; i < 111; i++) audio.append(voice, 1600);
        assertTrue(audio.expired());
        assertNull(audio.questionAfter(0.6));
    }

    @Test public void aPrematureVoskEndpointCannotShortenAnOptedInQuestion() {
        WakeAudio audio = new WakeAudio(true);
        for (int i = 0; i < 15; i++) audio.append(sound(200), 1600);
        for (int i = 0; i < 6; i++) audio.append(sound(0), 1600);
        assertFalse(audio.ended(true));
        assertNull(audio.questionAfter(0.8));
        for (int i = 0; i < 5; i++) audio.append(sound(450), 1600);
        for (int i = 0; i < 11; i++) audio.append(sound(0), 1600);
        assertTrue(audio.ended(true));
        short[] tail = audio.questionAfter(0.8);
        assertNotNull(tail);
        // The last syllable follows the short pause and remains intact.
        assertTrue(tail[tail.length - 12 * 1600] > 200);
    }

    @Test public void varyingReadSizeDoesNotShiftWakePrefixBoundary() {
        short[] source = new short[16000];
        Arrays.fill(source, 3591, 7800, (short) 28000);
        Arrays.fill(source, 7800, source.length, (short) 2045);
        short[] reference = null;
        for (int packet : new int[]{1600, 777, 1, 160, 1024}) {
            var audio = new WakeAudio(true);
            for (int i = 0; i < source.length; i += packet) {
                short[] block = Arrays.copyOfRange(source, i, Math.min(i + packet, source.length));
                audio.append(block, block.length);
            }
            for (int i = 0; i < 11; i++) audio.append(sound(0), 1600);
            short[] tail = audio.questionAfter(.55);
            assertNotNull(tail);
            if (reference != null) assertArrayEquals(reference, tail);
            reference = tail;
        }
    }

    @Test public void missingVoiceAndShortImpulsesAreNotValidInput() {
        var audio = new WakeAudio(false);
        audio.append(sound(900),1600);
        for (int i = 0; i < 7; i++) audio.append(sound(0),1600);
        assertFalse(audio.ended(false));
        audio.append(sound(0),1600);
        assertTrue(audio.ended(false));
        assertFalse(audio.hasSpeech());
    }

    @Test public void repeatedOldPcmIsRetriedButChangingAudioIsKept() {
        var stream = new WakeStream(16000);
        short[] pcm = sound(500);
        Random random = new Random(534);
        for (int n = 0; n < 60; n++) {
            pcm[0] = (short) random.nextInt();
            assertEquals(WakeStream.Frame.DECODE, stream.accept(pcm, pcm.length, false));
        }
        boolean recovered = false;
        for (int n = 0; n < 40; n++) {
            if (stream.accept(pcm, pcm.length, false) == WakeStream.Frame.RETRY) {
                recovered = true;
                break;
            }
        }
        assertTrue(recovered);
        assertTrue(stream.missingInput());
        assertTrue(stream.useSpeechSource());
        stream.newCapture();
        stream.accept(pcm, pcm.length, false);
        assertFalse(stream.missingInput());
        stream.failedCapture();
        assertTrue(stream.missingInput());
        assertFalse(stream.useSpeechSource());
    }

    @Test public void questionAndLiveMicAreMutuallyExclusive() {
        short[] samples = {1, 2, 3};
        var question = MicHandoff.question(samples);
        assertTrue(question.isQuestion());
        assertNull(question.take());
        assertTrue(question.hasQuestion());
        assertSame(samples, question.takeQuestion());
        assertFalse(question.hasQuestion());
        assertNull(question.takeQuestion());
        assertFalse(question.awaitTaken(0));
        assertEquals(3, samples[2]); // Now owned exclusively by the local decoder.
    }

    @Test public void failedPanelOrExpiredQuestionWipesAudio() {
        short[] samples = {4, 5, 6};
        var question = MicHandoff.question(samples);
        assertFalse(question.awaitTaken(0));
        assertNull(question.takeQuestion());
        assertArrayEquals(new short[3], samples);
        question = MicHandoff.question(new short[]{1});
        question.decline();
        assertFalse(question.hasQuestion());
        assertNull(question.takeQuestion());
    }
}

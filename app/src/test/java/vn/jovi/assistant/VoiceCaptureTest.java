package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;
import static vn.jovi.assistant.WakeStream.Frame.*;

public class VoiceCaptureTest {
    @Test public void aConfirmationCannotUseTheSystemRecognizerEvenAfterOptIn() {
        assertFalse(VoiceInput.allowPanelProvider(false, true));
        assertFalse(VoiceInput.allowPanelProvider(false, false));
        assertFalse(VoiceInput.allowPanelProvider(true, false));
        assertTrue(VoiceInput.allowPanelProvider(true, true));
    }

    @Test public void muteSkipsDecodingWithoutDroppingQuietSpeechOrTrailingSilence() {
        var stream = new WakeStream(16000);
        short[] frame = {0, 0, 0, -1};
        assertEquals(SILENT, stream.accept(frame, 3)); // unread tail of a reused buffer
        assertEquals(DECODE, stream.accept(frame, 4));
        assertEquals(DECODE, stream.accept(frame, 3)); // trailing silence ends the wake phrase
        stream.newCapture();
        assertEquals(SILENT, stream.accept(frame, 3));
    }

    @Test public void mutedInputRetriesOnlyThreeTimesAndRecoversOnFirstRealSample() {
        var stream = new WakeStream(16000);
        short[] silent = new short[1600];
        for (int attempt = 0; attempt < 3; attempt++) {
            stream.newCapture();
            for (int i = 0; i < 39; i++) assertEquals(SILENT, stream.accept(silent, silent.length));
            assertEquals(RETRY, stream.accept(silent, silent.length));
        }
        stream.newCapture();
        for (int i = 0; i < 500; i++) assertEquals(SILENT, stream.accept(silent, silent.length));
        assertEquals(DECODE, stream.accept(new short[]{1}, 1));
        for (int i = 0; i < 39; i++) assertEquals(DECODE, stream.accept(silent, silent.length));
        assertEquals(RETRY, stream.accept(silent, silent.length));
    }

    @Test public void noDataTimeoutIsMeasuredFromLastSuccessfulRead() {
        assertFalse(WakeStream.stalled(1300, 5299));
        assertTrue(WakeStream.stalled(1300, 5300));
        assertFalse(WakeStream.stalled(5300, 5301));
    }

    @Test public void trailingSilenceFeedsDecoderAndMuteHasIndependentTimer() {
        var stream = new WakeStream(16000);
        var quiet = new short[1600];
        stream.newCapture();
        for (int i=0; i<38; i++) assertEquals(SILENT, stream.accept(quiet, quiet.length, false));
        assertEquals(DECODE, stream.accept(new short[]{311}, 1, false));
        for (int i=0; i<39; i++) assertEquals(DECODE, stream.accept(quiet, quiet.length, false));
        for (int i=0; i<39; i++) assertEquals(DECODE, stream.accept(quiet, quiet.length, true));
        assertEquals(RETRY, stream.accept(quiet, quiet.length, true));
    }

    @Test public void stuckDriverRetriesAfterDitherAndBacksOff() {
        var stream = new WakeStream(16000);
        var empty = new short[1600];
        for (int attempt = 0; attempt < 7; attempt++) {
            stream.newCapture();
            assertEquals(attempt % 2 == 1, stream.useSpeechSource());
            assertEquals(DECODE, stream.accept(new short[]{-5, 2, 4}, 3, false));
            int threshold = 40 << Math.min(4, attempt);
            for (int i = 1; i < threshold; i++) assertEquals(DECODE, stream.accept(empty, 1600, false));
            assertEquals(RETRY, stream.accept(empty, 1600, false));
        }
        stream.newCapture();
        assertEquals(DECODE, stream.accept(new short[]{Short.MIN_VALUE}, 1, false));
        for (int i = 0; i < 39; i++) assertEquals(DECODE, stream.accept(empty, 1600, false));
        assertEquals(RETRY, stream.accept(empty, 1600, false));
        assertEquals(DECODE, stream.accept(new short[]{311}, 1, false));
        stream.newCapture();
        for (int i = 0; i < 39; i++) assertEquals(SILENT, stream.accept(empty, 1600, false));
        assertEquals(RETRY, stream.accept(empty, 1600, false));
    }

    @Test public void evenWeakSoundResetsZeroTimerWithoutLosingEndOfPhrase() {
        var stream = new WakeStream(16000);
        var empty = new short[1600];
        for (int n = 0; n < 40; n++) {
            assertEquals(DECODE, stream.accept(new short[]{0, -1}, 2, false));
            for (int j = 0; j < 39; j++) assertEquals(DECODE, stream.accept(empty, 1600, false));
        }
    }

    @Test public void ditherOnlyRoutesRetryTwiceAndRecoverOnQuietInput() {
        var stream = new WakeStream(16000);
        short[] dither = new short[1600];
        java.util.Arrays.fill(dither, (short) 2);
        for (int attempt = 0; attempt < 2; attempt++) {
            stream.newCapture();
            for (int n=1; n<(40 << attempt); n++) assertEquals(DECODE, stream.accept(dither, 1600, false));
            assertEquals(RETRY, stream.accept(dither, 1600, false));
            assertTrue(stream.missingInput());
        }
        stream.newCapture();
        for (int i=0; i<800; i++) assertEquals(DECODE, stream.accept(dither, 1600, false));
        assertTrue(stream.missingInput());
        assertEquals(DECODE, stream.accept(new short[]{-3}, 1, false));
        assertFalse(stream.missingInput());
    }

    @Test public void systemSilenceWarnsUntilAudioComesBack() {
        var stream = new WakeStream(16000);
        short[] empty = new short[1600];
        for (int i=0; i<39; i++) stream.accept(empty, 1600, true);
        assertFalse(stream.missingInput());
        assertEquals(RETRY, stream.accept(empty, 1600, true));
        assertTrue(stream.missingInput());
        stream.newCapture();
        assertTrue(stream.missingInput());
        stream.accept(new short[]{440}, 1, false);
        assertFalse(stream.missingInput());
    }
}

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
}

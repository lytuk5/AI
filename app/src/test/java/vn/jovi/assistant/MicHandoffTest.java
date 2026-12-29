package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class MicHandoffTest {
    private final VoiceRecorder mic = new VoiceRecorder() {
        public void startRecording() { fail(); }
        public int getState() { return 1; }
        public int getRecordingState() { return 3; }
        public int read(short[] data, int offset, int count, int mode) { return 0; }
        public boolean silenced() { return false; }
        public void stop() { fail(); }
        public void release() { fail(); }
    };

    @Test public void onlyOneCommandCanInheritTheRecorder() {
        var handoff = new MicHandoff(mic);
        assertSame(mic, handoff.take());
        assertNull(handoff.take());
        handoff.decline();
        assertTrue(handoff.awaitTaken(0));
    }

    @Test public void missingPanelLeavesReleaseToListener() {
        var handoff = new MicHandoff(mic);
        handoff.decline();
        assertNull(handoff.take());
        assertFalse(handoff.awaitTaken(100));
    }

    @Test public void lateCallbackCannotClaimAnExpiredRecorder() {
        var handoff = new MicHandoff(mic);
        assertFalse(handoff.awaitTaken(1));
        assertNull(handoff.take());
    }

    @Test public void shutdownCannotReleaseAClaimedMicrophone() {
        var handoff = new MicHandoff(mic);
        assertSame(mic, handoff.take());
        Thread.currentThread().interrupt();
        try { assertTrue(handoff.awaitTaken(100)); }
        finally { Thread.interrupted(); }
    }

    @Test public void shutdownBeforeClaimRevokesOffer() {
        var handoff = new MicHandoff(mic);
        Thread.currentThread().interrupt();
        try {
            assertFalse(handoff.awaitTaken(3000));
            assertTrue(Thread.currentThread().isInterrupted());
            assertNull(handoff.take());
        } finally { Thread.interrupted(); }
    }
}

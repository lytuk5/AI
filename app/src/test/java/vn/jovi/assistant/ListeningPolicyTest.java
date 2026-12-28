package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public class ListeningPolicyTest {
    @Test public void blockedWakeSleepsUntilSignalOrSafetyCheck() {
        assertEquals(5000L, WakeService.standbyDelay(true, 0, 0));
        assertEquals(5000L, WakeService.standbyDelay(false, 1, -1));
        assertEquals(5000L, WakeService.standbyDelay(true, 2, 1));
    }

    @Test public void wakeHonorsDeadlineAndResumesImmediatelyWhenEligible() {
        assertEquals(5000L, WakeService.standbyDelay(false, 0, 16000));
        assertEquals(170L, WakeService.standbyDelay(false, 0, 170));
        assertEquals(0L, WakeService.standbyDelay(false, 0, 0));
        assertEquals(0L, WakeService.standbyDelay(false, 0, -50));
    }

    @Test public void silenceOrPartialRecognitionNeverStartsASecondTimedWindow() {
        assertTrue(VoiceInput.canRetryAfterTimeout(false, false));
        assertFalse(VoiceInput.canRetryAfterTimeout(true, false));
        assertFalse(VoiceInput.canRetryAfterTimeout(false, true));
        assertFalse(VoiceInput.canRetryAfterTimeout(true, true));
    }
}

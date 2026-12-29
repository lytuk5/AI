package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;
import static vn.jovi.assistant.BackgroundWake.Input.*;

public class BackgroundWakeRecoveryTest {
    @Test public void silencedIsImmediatelyDifferentFromQuietOrDisconnectedAudio() {
        assertEquals(SILENCED, BackgroundWake.input(true, false));
        assertEquals(SILENCED, BackgroundWake.input(true, true));
        assertEquals(NO_SIGNAL, BackgroundWake.input(false, true));
        assertEquals(LISTENING, BackgroundWake.input(false, false));
    }

    @Test public void returningToTheAppOrFinishingACallDoesNotCutAHealthyPhrase() {
        assertFalse(BackgroundWake.reopen(PREPARING, false));
        assertFalse(BackgroundWake.reopen(LISTENING, false));
        assertTrue(BackgroundWake.reopen(RETRYING, false));
        assertTrue(BackgroundWake.reopen(NO_SIGNAL, false));
        assertTrue(BackgroundWake.reopen(SILENCED, false));
    }

    @Test public void removingAnInputAlwaysDiscardsTheOldCapture() {
        for (var state : BackgroundWake.Input.values()) assertTrue(BackgroundWake.reopen(state, true));
    }

    @Test public void onlyFailedRecorderStartsAndStallsUseLongWaits() {
        assertEquals(15000, BackgroundWake.retryDelay(15000, false, false));
        assertEquals(250, BackgroundWake.retryDelay(15000, true, false));
        assertEquals(250, BackgroundWake.retryDelay(15000, false, true));
        assertEquals(250, BackgroundWake.retryDelay(15000, true, true));
    }

    @Test public void lockscreenLaunchAndNotificationWindowsDoNotOverlap() {
        assertTrue(BackgroundWake.freshLaunch(500, 500, 3, 3, 0, false));
        assertTrue(BackgroundWake.freshLaunch(1999, 500, 3, 3, 0, false));
        assertFalse(BackgroundWake.freshLaunch(2000, 500, 3, 3, 0, false));
        assertFalse(BackgroundWake.freshLaunch(499, 500, 3, 3, 0, false));
        assertFalse(BackgroundWake.freshLaunch(500, -1, 3, 3, 0, false));
    }

    @Test public void interruptedOrOverlappingTurnsCannotStartACommandAfterUnlock() {
        for (boolean restored : new boolean[]{false, true}) {
            assertFalse(BackgroundWake.freshLaunch(501, 500, 3, 4, 0, restored));
            assertFalse(BackgroundWake.freshLaunch(501, 500, 3, 3, 1, restored));
            assertFalse(BackgroundWake.freshLaunch(501, 500, 3, 3, 2, restored));
            assertFalse(BackgroundWake.freshLaunch(499, 500, 3, 3, 0, restored));
        }
        assertTrue(BackgroundWake.freshLaunch(4000, 500, 3, 3, 0, true));
    }
}

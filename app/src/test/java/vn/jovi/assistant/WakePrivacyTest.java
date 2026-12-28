package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public class WakePrivacyTest {
    @Test public void thirdPartyRecognizerRequiresOptInAndANewRequest() {
        for (int mask = 0; mask < 8; mask++) {
            assertEquals(mask == 1, WakePanel.useSystemSpeech(
                    (mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0));
        }
    }

    @Test public void staleOrInterruptedWakeDoesNotOpenMicrophone() {
        assertTrue(WakeService.currentDetection(20, 3019, 4, 4, 0));
        assertFalse(WakeService.currentDetection(20, 3020, 4, 4, 0));
        assertFalse(WakeService.currentDetection(20, 19, 4, 4, 0));
        assertFalse(WakeService.currentDetection(-1, 0, 4, 4, 0));
        assertFalse(WakeService.currentDetection(20, 21, 4, 5, 0));
        assertFalse(WakeService.currentDetection(20, 21, 4, 4, 1));
        assertFalse(WakeUnlockActivity.isFresh(-1, 50));
    }

    @Test public void overlappingOrOutOfOrderWakeWordsDoNotCountTwice() {
        assertTrue(WakeAlias.validWord(-1, 0, .4, .93));
        assertTrue(WakeAlias.validWord(.4, .4, .9, .93));
        assertTrue(WakeAlias.validWord(.4, 1, 1.4, .93));
        assertFalse(WakeAlias.validWord(.4, 1.01, 1.41, .93));
        assertFalse(WakeAlias.validWord(.4, .3, .8, .95));
        assertFalse(WakeAlias.validWord(.4, -.2, .3, .99));
        assertFalse(WakeAlias.validWord(.4, .5, Double.NaN, 1));
        assertFalse(WakeAlias.validWord(.4, .5, .9, .50));
        assertFalse(new WakeAlias("luna").matches(null));
    }

    @Test public void microphoneRetryIsBoundedForAllIntegers() {
        assertEquals(15000, WakeService.nextRetryDelay(Integer.MAX_VALUE));
        assertEquals(500, WakeService.nextRetryDelay(Integer.MIN_VALUE));
    }
}

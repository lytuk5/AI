package vn.jovi.assistant;

import static org.junit.Assert.assertEquals;
import org.junit.Test;

public final class WakeRestartTest {
    @Test public void reminderOnlyAfterOptInIfStoppedAndVisible() {
        for (int mask = 0; mask < 8; mask++) {
            assertEquals(mask == 5, WakeBootReceiver.shouldRemind(
                    (mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0));
        }
    }

    @Test public void microphoneRecoveryNeverBusyLoopsOrOverflows() {
        int delay = 250;
        for (int expected : new int[]{500, 1000, 2000, 4000, 8000, 15000}) {
            delay = WakeService.nextRetryDelay(delay);
            assertEquals(expected, delay);
        }
        for (int retry = 0; retry < 10000; retry++) {
            delay = WakeService.nextRetryDelay(delay);
            assertEquals(15000, delay);
        }
    }
}

package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class WakeReadinessTest {
    @Test public void startingRecorderNeverPromisesAnAlertOrPanel() {
        for (boolean panel : new boolean[]{false, true}) {
            for (boolean blocked : new boolean[]{false, true}) {
                assertEquals(R.string.wake_service_preparing, WakeService.readyStatus(false, panel, blocked));
            }
        }
    }

    @Test public void mutedResponseNeedsAttentionWhenThereIsNoPanel() {
        assertEquals(R.string.wake_response_blocked, WakeService.readyStatus(true, false, true));
        assertEquals(R.string.wake_notification_ready, WakeService.readyStatus(true, false, false));
    }

    @Test public void panelDoesNotRequireResponseNotifications() {
        assertEquals(R.string.wake_panel_ready, WakeService.readyStatus(true, true, true));
        assertEquals(R.string.wake_panel_ready, WakeService.readyStatus(true, true, false));
    }
}

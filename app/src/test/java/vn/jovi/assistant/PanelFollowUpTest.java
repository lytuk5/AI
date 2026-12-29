package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public class PanelFollowUpTest {
    @Test public void noMicWithoutOptIn() {
        var panel = new PanelFollowUp();
        assertFalse(panel.canBegin());
        assertFalse(panel.begin(5));
        panel.reset(false);
        assertFalse(panel.begin(10));
        assertFalse(panel.finish(11));
    }

    @Test public void twoTurnsAtMostAndNoConcurrentListener() {
        var panel = new PanelFollowUp();
        panel.reset(true);
        assertTrue(panel.begin(0));
        assertTrue(panel.active());
        assertFalse(panel.begin(1));
        assertTrue(panel.finish(100));
        assertFalse(panel.finish(101));
        assertTrue(panel.canBegin());
        assertTrue(panel.begin(200));
        assertTrue(panel.finish(220));
        assertFalse(panel.canBegin());
        assertFalse(panel.begin(250));
    }

    @Test public void revokedOptInOrCloseDiscardsPendingResults() {
        var panel = new PanelFollowUp();
        panel.reset(true);
        assertTrue(panel.begin(200));
        panel.reset(false);
        assertFalse(panel.active());
        assertFalse(panel.finish(201));
        assertFalse(panel.begin(202));
    }

    @Test public void delayedOrOutOfOrderResultExhaustsAllowance() {
        var panel = new PanelFollowUp();
        for (long delta : new long[] {-1L, PanelFollowUp.LIMIT_MS, 80_000L}) {
            panel.reset(true);
            assertFalse(panel.begin(-1));
            assertTrue(panel.begin(40));
            assertFalse(panel.finish(40 + delta));
            assertFalse(panel.canBegin());
        }
        panel.reset(true);
        assertTrue(panel.begin(100));
        assertTrue(panel.finish(100 + PanelFollowUp.LIMIT_MS - 1));
    }

    @Test public void nonCompletedSpeechAndHiddenOrBusyPanelCannotAutoListen() {
        for (int mask = 0; mask < 8; mask++) {
            assertEquals(mask == 1, PanelFollowUp.mayReopen(
                    (mask & 1) != 0, (mask & 2) != 0, (mask & 4) != 0));
        }
    }

    @Test public void exactStopsAndDismissalsInBothLanguages() {
        for (String phrase : new String[] {"Dừng", "DỪNG LẠI!", "Dung nghe", "Hủy", "Thôi nhé",
                "Thôi cảm ơn", "Đóng khung lại", "Tạm biệt", "Jovi, stop", "Stop listening.", "Dismiss"}) {
            assertTrue(phrase, PanelFollowUp.dismisses(phrase));
        }
    }

    @Test public void stopWordsInsideSpeechAreNotPanelControls() {
        for (String phrase : new String[] {"dừng video", "dừng đọc", "đừng dừng", "đóng ứng dụng",
                "đóng khung rồi gọi mẹ", "xác nhận", "nhắn cho Lan là tạm biệt",
                "stop music", "don't stop", "stop listening and send", "yes", ""}) {
            assertFalse(phrase, PanelFollowUp.dismisses(phrase));
        }
        assertFalse(PanelFollowUp.dismisses(null));
    }
}

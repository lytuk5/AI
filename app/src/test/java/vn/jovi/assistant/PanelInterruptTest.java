package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class PanelInterruptTest {
    @Test public void fullStopOnly() {
        for (String phrase : new String[]{"Dừng lại!", "THÔI BỎ ĐI", "Đừng nói", "ngừng đọc", "Stop reading."})
            assertTrue(phrase, PanelInterrupt.stop(phrase));
        for (String phrase : new String[]{"Đồng ý", "xác nhận", "mở Zalo", "dừng lại rồi mở Zalo",
                "tin nhắn dừng lại", "không dừng lại", "làm ơn mở nhạc", "stop and continue", null})
            assertFalse(phrase, PanelInterrupt.stop(phrase));
    }

    @Test public void noSelfInterruption() {
        for (String output : new String[]{"Hãy nói “Dừng lại” nhé.", "Thôi, bỏ đi.", "Say STOP now.", "", null})
            assertFalse(output, PanelInterrupt.safeAnswer(output));
        assertTrue(PanelInterrupt.safeAnswer("Pin còn 72 phần trăm."));
    }

    @Test public void neverListenForPermission() {
        for (int flags = 0; flags < 32; flags++)
            assertEquals(flags == 1, PanelInterrupt.mayBegin((flags & 1) != 0, (flags & 2) != 0,
                    (flags & 4) != 0, (flags & 8) != 0, (flags & 16) != 0, "Pin còn 72%"));
        assertFalse(PanelInterrupt.mayBegin(true,false,false,false,false, "Bạn có thể nói dừng lại."));
        assertTrue(PanelInterrupt.LIMIT_MS <= 12000);
        assertTrue(PanelFollowUp.dismisses("Thôi bỏ đi"));
    }
}

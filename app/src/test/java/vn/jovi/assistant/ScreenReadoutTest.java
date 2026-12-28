package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class ScreenReadoutTest {
    @Test public void conversationalButExplicitReadCommands() {
        for (String s : new String[]{"Jovi ơi, đọc giúp mình chữ trên màn hình nhé!",
                "Bạn có thể đọc to nội dung đang hiển thị trên màn hình được không?",
                "Đọc toàn bộ văn bản trên màn hình cho tôi nghe", "doc man hinh hien tai",
                "Read my screen aloud", "Could you read the text on this screen for me?"}) {
            assertEquals(s, ScreenInput.Action.READ, ScreenInput.parse(s).action());
        }
        for (String s : new String[]{"Tóm tắt giúp tôi nội dung trên màn hình này",
                "Please summarise the text on my screen"}) {
            assertEquals(s, ScreenInput.Action.SUMMARY, ScreenInput.parse(s).action());
        }
        for (String s : new String[]{"Đừng đọc chữ trên màn hình", "Đọc màn hình rồi nhắn An",
                "Đọc tin nhắn cho tôi nghe", "Please do not read my screen", "Read screen and type send"}) {
            assertNull(s, ScreenInput.parse(s));
        }
        assertEquals(ScreenInput.Action.TYPE, ScreenInput.parse("Nhập đọc màn hình").action());
    }

    @Test public void sortsByPositionAndNormalizesDuplicatesWithoutLosingAccents() {
        var page = new ScreenReadout();
        page.add(80, 15, "Hẹn gặp lại!", "unused", false);
        page.add(10, 240, "", "Toán", false);
        page.add(10, 20, "Lịch học", null, false);
        page.add(10, 21, "LỊCH  HỌC", null, false);
        page.add(90, 10, "Toan", null, false);
        assertEquals("Lịch học. Toán. Hẹn gặp lại! Toan", page.extract(false, true));
    }

    @Test public void checksSecretsAcrossLabelsEvenOutsideTheSpokenExcerpt() {
        for (boolean summary : new boolean[]{true,false}) {
            var page = new ScreenReadout();
            page.add(1, 2, "A public news report with several paragraphs. ".repeat(30), null, summary);
            page.add(60, 2, "Mã xác", null, summary);
            page.add(40, 2, "unrelated title", null, summary);
            page.add(70, 2, "thực", null, summary);
            assertNull(page.extract(summary, true));
        }
        var page = new ScreenReadout();
        page.add(5, 10, "123", null, false);
        page.add(5, 20, "123", null, false);
        assertNull(page.extract(false, true));
    }

    @Test public void summarySkipsControlDescriptionsAndReadingSignalsTruncation() {
        var summary = new ScreenReadout();
        summary.add(0, 1, null, "This is an accessibility button with a very long label.", true);
        assertEquals("", summary.extract(true, false));
        var page = new ScreenReadout();
        assertTrue(page.add(1, 1, "a".repeat(ScreenReadout.LIMIT - 2) + "😀end", null, false));
        String value = page.extract(false, false);
        assertEquals("a".repeat(ScreenReadout.LIMIT - 2) + "…", value);
        assertFalse(page.add(2, 1, "x".repeat(8192), null, false));
        assertNull(page.extract(false, false));
    }
}

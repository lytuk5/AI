package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;
import static vn.jovi.assistant.ScreenInput.Action.*;

public class ScreenInputTest {
    @Test public void distinguishesReadingFromMessaging() {
        for (String phrase : new String[]{"Jovi Jovi, đọc chữ trên màn hình!", "Đọc nội dung màn hình",
                "doc man hinh", "read the screen"}) {
            assertEquals(phrase, READ, ScreenInput.parse(phrase).action());
        }
        for (String phrase : new String[]{"Đọc tin nhắn mới nhất", "Nhận cuộc gọi", "nhan cuoc goi den",
                "nhan tin cho An", "Mở YouTube", "Mở ứng dụng", "Đừng đọc màn hình", "", null}) {
            assertNull(phrase, ScreenInput.parse(phrase));
        }
    }

    @Test public void navigationRequiresAnExactPhrase() {
        assertEquals(BACK, ScreenInput.parse("Quay lại").action());
        assertEquals(BACK, ScreenInput.parse("Go back").action());
        assertEquals(HOME, ScreenInput.parse("Về màn hình chính").action());
        assertEquals(HOME, ScreenInput.parse("Go home").action());
        assertEquals(RECENTS, ScreenInput.parse("Ứng dụng gần đây").action());
        assertEquals(RECENTS, ScreenInput.parse("show recent apps").action());
        assertTrue(ScreenInput.parse("Đa nhiệm").navigation());
        assertFalse(ScreenInput.parse("Đọc màn hình").navigation());
        assertNull(ScreenInput.parse("Quay lại và bấm gửi"));
    }

    @Test public void scrollsOnlyInAnExplicitDirection() {
        assertEquals(UP, ScreenInput.parse("Cuộn lên").action());
        assertEquals(DOWN, ScreenInput.parse("Cuộn xuống").action());
        assertEquals(LEFT, ScreenInput.parse("Cuộn sang trái").action());
        assertEquals(RIGHT, ScreenInput.parse("Cuộn sang phải").action());
        assertEquals(RIGHT, ScreenInput.parse("Scroll right").action());
        assertNull(ScreenInput.parse("Cuộn"));
    }

    @Test public void clickedLabelsAndEnteredTextRemainDistinct() {
        assertEquals(new ScreenInput(CLICK, "tìm kiếm"), ScreenInput.parse("Jovi, bấm Tìm kiếm."));
        assertEquals(new ScreenInput(CLICK, "tin nhắn"), ScreenInput.parse("Nhấn Tin nhắn"));
        assertEquals(new ScreenInput(TYPE, "Thử Jovi nhé!"), ScreenInput.parse("Jovi, nhập Thử Jovi nhé!"));
        assertEquals(new ScreenInput(TYPE, "Android"), ScreenInput.parse("gõ Android"));
        assertNull(ScreenInput.parse("Bấm   "));
        assertNull(ScreenInput.parse("Nhập"));
    }
}

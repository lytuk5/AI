package vn.jovi.assistant;

import org.junit.Test;
import java.util.ArrayList;
import static org.junit.Assert.*;

public class CommandSessionTest {
    @Test public void systemToolsHaveVietnameseAndEnglishAliases() {
        assertEquals("settings", AppCommands.systemAlias("Cài đặt"));
        assertEquals("settings", AppCommands.systemAlias("Settings"));
        assertEquals("clock", AppCommands.systemAlias("dong ho"));
        assertEquals("clock", AppCommands.systemAlias("Clock"));
        assertEquals("", AppCommands.systemAlias("Cài đặt Bluetooth"));
        assertFalse(CommandSession.simpleLaunch("Mở kết quả thứ hai"));
    }
    @Test public void freeLaunchCannotDispatchDeviceOrCompoundAction() {
        assertTrue(CommandSession.simpleLaunch("Jovi Jovi mở YouTube"));
        assertTrue(CommandSession.simpleLaunch("Mở ứng dụng Zalo"));
        assertTrue(CommandSession.simpleLaunch("Open app Clock"));
        for (String text : new String[]{"Mở đèn pin", "Mở cài đặt Bluetooth", "open Wi-Fi settings",
                "Open YouTube and search for weather", "Mở YouTube rồi tìm nhạc",
                "Nhận cuộc gọi", "Gửi tin nhắn", "Chặn số 0123456789", "Đọc màn hình", "Hẹn giờ 2 phút"}) {
            assertFalse(text, CommandSession.simpleLaunch(text));
        }
    }
    @Test public void oneConfirmationExecutesOnlyTheReviewedCommand() {
        var flow = new CommandSession.Confirmation();
        var done = new ArrayList<String>();
        flow.request("đọc màn hình", 100, done::add);
        assertTrue(flow.pending());
        assertTrue(done.isEmpty());
        assertTrue(flow.consume("Xác nhận!", 111));
        assertFalse(flow.pending());
        assertFalse(flow.consume("confirm", 112));
        assertEquals(1, done.size());
        assertEquals("đọc màn hình", done.get(0));
    }
    @Test public void refuseExpiredOrUnrelatedOrCancelled() {
        var flow = new CommandSession.Confirmation();
        for (String phrase : new String[]{"không xác nhận", "đừng làm", "hủy", "huy", "yes but no",
                "Xác nhận và mở Zalo", "mở YouTube", " ", "ok cancel", "open"}) {
            flow.request("Tắt đèn pin", 1, cmd -> fail(cmd));
            assertFalse(phrase, flow.consume(phrase, 200));
            assertFalse(flow.pending());
        }
        flow.request("read screen", 100, cmd -> fail(cmd));
        assertFalse(flow.consume("confirm", 45100));
        flow.request("read screen", 200, cmd -> fail(cmd));
        flow.clear();
        assertFalse(flow.consume("confirm", 201));
    }
}

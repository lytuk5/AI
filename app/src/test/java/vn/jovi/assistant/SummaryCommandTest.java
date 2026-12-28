package vn.jovi.assistant;

import static org.junit.Assert.*;
import org.junit.Test;
import static vn.jovi.assistant.WorkspaceRequest.Target.*;

public class SummaryCommandTest {
    @Test public void spokenRequests() {
        for (var p : new String[]{"Jovi, tóm tắt cuộc trò chuyện", "tóm tắt lại nội dung cuộc hội thoại",
                "Tóm tắt đoạn chat này giúp mình nhé!", "tom tat cuoc tro chuyen", "Summarize this conversation"})
            assertEquals(p, SUMMARY, WorkspaceRequest.parse(p).target());
        for (var p : new String[]{"Nghe rồi tóm tắt cuộc trò chuyện", "Tóm tắt cuộc họp", "recap my meeting"})
            assertEquals(p, LISTEN, WorkspaceRequest.parse(p).target());
        for (var p : new String[]{"Đọc và tóm tắt tin nhắn", "Tóm tắt các tin nhắn mới", "summarise messages"})
            assertEquals(p, MESSAGES, WorkspaceRequest.parse(p).target());
    }

    @Test public void noUnintendedOpen() {
        for (var p : new String[]{"Đừng tóm tắt cuộc trò chuyện", "nhắn Lan tóm tắt cuộc họp",
                "tóm tắt tin nhắn rồi gọi Lan", "read screen", "Tóm tắt màn hình", "Tóm tắt tin nhắn OTP 123456"})
            assertNull(p, WorkspaceRequest.parse(p));
        assertEquals(PLANNER, WorkspaceRequest.parse("Ghi chú tóm tắt cuộc trò chuyện").target());
        assertEquals(PLANNER, WorkspaceRequest.parse("Tóm tắt lịch hôm nay").target());
    }
}

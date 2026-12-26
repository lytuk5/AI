package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class RoutingFixesTest {
    @Test public void standaloneApprovalsNeverStartAnotherOperation() {
        for (String phrase : new String[]{"Xác nhận", "xác nhận!", "Gửi đi", "send it", "Gọi đi",
                "confirm", "Đồng ý", "mở bản nháp", "yes"}) {
            assertTrue(phrase, CommandSession.orphanConfirmation(CommandParser.command(phrase)));
        }
        assertFalse(CommandSession.orphanConfirmation("mở youtube"));
    }

    @Test public void noOperationsFromNegatedIntents() {
        for (String phrase : new String[]{"Đừng gọi cho An", "Jovi, không gọi cho mẹ", "dung gui tin nhan",
                "Đừng bấm Gửi", "Không xác nhận", "Please don't call Mum", "Hãy hủy việc đó", "Do not send it"}) {
            assertTrue(phrase, CommandSession.negated(CommandParser.command(CommandSession.request(phrase))));
        }
        for (String phrase : new String[]{"Dừng video", "Đọc màn hình", "Trả lời là đừng gọi cho An",
                "Nhắn cho Hà là không gọi nữa", "Dừng đọc", "Bấm Hủy", "Không khí là gì?"}) {
            assertFalse(phrase, CommandSession.negated(CommandParser.command(phrase)));
        }
        assertEquals("gọi cho Mẹ!", CommandSession.request("Jovi, giúp tôi gọi cho Mẹ!"));
    }

    @Test public void preserveSearchAndResultThroughMultiStepRequests() {
        for (String phrase : new String[]{"Mở YouTube tìm video học Python rồi phát video thứ hai",
                "Jovi, mở YouTube, tìm video học Python và phát kết quả thứ 2",
                "Tìm video học Python trên YouTube, rồi phát video số hai"}) {
            var request = YouTubeSearch.searchAndPlay(phrase);
            assertNotNull(phrase, request);
            assertEquals("học Python", request.query());
            assertEquals(2, request.result());
            assertFalse(CommandSession.simpleLaunch(phrase));
        }
        assertEquals(3, YouTubeSearch.searchAndPlay("mo youtube roi tim nhac hoc tieng Anh roi phat video thu ba").result());
        assertEquals(1, YouTubeSearch.searchAndPlay("Open YouTube then search for cats and play the first video").result());
        assertTrue(YouTubeSearch.needsQuery("Mở YouTube rồi tìm"));
        assertTrue(YouTubeSearch.needsQuery("Tìm video trên YouTube"));
        assertFalse(YouTubeSearch.needsQuery("Tìm video học Python"));
    }

    @Test public void protectSearchTermsAndRejectUnknownSelections() {
        assertTrue(YouTubeSearch.malformedSequence("Tìm video hồ Gươm trên YouTube rồi phát video thứ 99"));
        assertNull(YouTubeSearch.searchAndPlay("Tìm video hồ Gươm trên YouTube rồi phát video thứ 99"));
        assertNull(YouTubeSearch.searchAndPlay("Tìm mã kích hoạt 123456 rồi phát video thứ ba"));
        assertTrue(YouTubeSearch.unsafe("Tìm video mã OTP 123456 trên YouTube"));
        assertTrue(YouTubeSearch.unsafe("Search for my address on YouTube"));
        assertFalse(YouTubeSearch.unsafe("Tìm video căn bản Python trên YouTube"));
        assertFalse(CommandSession.media("Đừng tìm video mèo trên YouTube"));
        assertFalse(CommandSession.media("Trả lời là tìm video về Android"));
    }
}

package vn.jovi.assistant;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class YouTubeDialogueTest {
    private static String request(String text) {
        return NaturalPhrases.rewrite(CommandSession.request(text));
    }

    @Test public void separateCommandsUseTheExistingPermissionAndConfirmationRoutes() {
        String open = request("Mở YouTube");
        assertTrue(CommandSession.simpleLaunch(open));
        assertEquals("open youtube", CommandParser.appCommand(open));
        String query = request("Tìm nhạc thư giãn");
        assertEquals("tìm video nhạc thư giãn trên YouTube", query);
        assertTrue(CommandSession.media(query));
        assertFalse(YouTubeSearch.unsafe(query));
        assertNull(YouTubeSearch.searchAndPlay(query));
        String pick = request("Mở bài thứ hai");
        assertFalse(CommandSession.simpleLaunch(pick));
        assertTrue(CommandSession.media(pick));
        assertEquals(2, YouTubeControls.resultNumber(CommandParser.command(pick)));
        String lower = request("Nhỏ tiếng xuống một chút");
        assertEquals(DeviceInput.Kind.VOLUME_DOWN, DeviceInput.parse(lower).kind());
        for (String phrase : List.of(query, pick, lower)) {
            assertFalse(phrase, CommandSession.simpleLaunch(phrase));
            assertNull(phrase, new CommandSession().resolvePanelTopic(phrase, 10));
        }
    }

    @Test public void songSelectionIsLimitedToFiveExplicitVisibleResults() {
        String[] terms = {"Mở bài đầu tiên", "mo bai thu hai", "Bật bài hát thứ ba nhé",
                "Chọn bài số 4", "Phát bài nhạc thứ năm giúp mình với",
                "Mở giúp tôi bài thứ nhất", "Play the second song", "Open the third track please",
                "Phát video thứ tư", "Mở kết quả thứ 5"};
        for (int i = 0; i < terms.length; i++) {
            String text = request(terms[i]);
            assertFalse(text, CommandSession.simpleLaunch(text));
            assertEquals(text, 1 + i % 5, YouTubeControls.resultNumber(CommandParser.command(text)));
        }
        for (String invalid : List.of("Mở bài thứ sáu", "Mở bài thứ 2 hoặc thứ 3",
                "Mở bài số 0", "Open the sixth song", "Mở video thứ 13")) {
            String text = request(invalid);
            assertFalse(text, CommandSession.simpleLaunch(text));
            assertFalse(text, CommandSession.media(text));
        }
        assertTrue(CommandSession.simpleLaunch("Open Prime Video"));
        assertTrue(CommandSession.simpleLaunch("Mở Video Editor"));
    }

    @Test public void theSearchPreservesMusicAndRejectsUnsafeOrAmbiguousSelections() {
        for (String text : List.of("Tìm nhạc thư giãn trên YouTube rồi mở bài thứ hai",
                "Mở YouTube tìm nhạc thư giãn và chọn bài số 2")) {
            var search = YouTubeSearch.searchAndPlay(text);
            assertNotNull(text, search);
            assertEquals("nhạc thư giãn", search.query());
            assertEquals(2, search.result());
        }
        for (String text : List.of("Tìm OTP 123456 rồi mở bài thứ hai",
                "Tìm nhạc thư giãn rồi mở bài thứ chín", "Tìm nhạc rồi mở bài thứ hai rồi nhắn Hà",
                "Đừng mở bài thứ hai", "Nhắn cho An là mở bài thứ hai", "Ý tôi là mở bài thứ hai")) {
            assertNull(text, YouTubeSearch.searchAndPlay(text));
            assertEquals(text, 0, YouTubeControls.resultNumber(CommandParser.command(text)));
        }
    }

    @Test public void aCorrectionRequiresNewApprovalButKeepsTheOriginalDeadline() {
        var gate = new CommandSession.Confirmation();
        var done = new ArrayList<String>();
        gate.requestVideoResult("Mở bài thứ hai", 100, done::add);
        assertEquals("mở video thứ 3", gate.reviseVideoResult("Không, ý mình là bài thứ ba", 125));
        assertTrue(gate.pending());
        assertTrue(done.isEmpty());
        assertTrue(gate.consume("xác nhận", 150));
        assertEquals(List.of("mở video thứ 3"), done);
        assertFalse(gate.consume("xác nhận", 160));
        gate.requestVideoResult("Open the second song", 200, done::add);
        assertEquals("open video 1", gate.reviseVideoResult("I meant the first song", 45_199));
        assertFalse(gate.consume("yes", 45_200));
        assertEquals(1, done.size());
        gate.request("Tắt đèn pin", 250, done::add);
        assertNull(gate.reviseVideoResult("bài thứ 3", 300));
        assertFalse(gate.consume("bài thứ 3", 300));
        assertEquals(1, done.size());
    }

    @Test public void cancelPrivateDataNegationAndUnrelatedCommandsNeverEditTheRequest() {
        for (String text : List.of("đừng chọn bài thứ hai", "không mở bài thứ hai", "khong phat bai thu hai",
                "không chọn bài thứ hai", "không phải bài thứ hai", "thứ hai", "bài thứ 7", "hủy",
                "xác nhận và đổi sang bài thứ hai", "bài số 2 hay số 3", "nhắn Hà là bài thứ hai",
                "bài thứ 2, OTP 123456", "mở Zalo", "gọi An", "bài thứ hai và gửi tin nhắn")) {
            var gate = new CommandSession.Confirmation();
            gate.requestVideoResult("Mở bài thứ nhất", 100, cmd -> fail(cmd));
            assertNull(text, gate.reviseVideoResult(text, 110));
            assertFalse(text, gate.consume(text, 110));
            assertFalse(gate.pending());
        }
    }

    @Test public void searchPromptAcceptsOnlyTheQueryNotAnotherInstruction() {
        assertTrue(YouTubeSearch.needsQuery("Mở YouTube rồi tìm"));
        assertEquals("tìm video Nhạc không lời trên YouTube", YouTubeSearch.completeQuery("Nhạc không lời"));
        for (String text : List.of("Mở Zalo", "Đừng tìm", "hủy", "xác nhận", "mấy giờ rồi", "nói lại",
                "nhạc rồi mở bài thứ 2", "địa chỉ của tôi", "OTP 123456", "bài hát và mở video thứ 2",
                "nhắn Hà là chào", "b".repeat(501))) {
            assertNull(text, YouTubeSearch.completeQuery(text));
        }
    }
}

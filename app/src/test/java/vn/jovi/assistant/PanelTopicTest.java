package vn.jovi.assistant;

import org.junit.Test;
import java.util.List;

import static org.junit.Assert.*;
import static vn.jovi.assistant.ShortDialogue.Topic.*;

public class PanelTopicTest {
    @Test public void previewMatchesOnlyLocalTopicsAndHasNoSideEffects() {
        var session = new CommandSession();
        assertEquals(BATTERY.query, session.resolvePanelTopic("Kiểm tra giùm mình mức pin", 0));
        assertEquals(TIME.query, session.resolvePanelTopic("Coi giúp tui giờ với", 0));
        assertEquals(DATE.query, session.resolvePanelTopic("Xem giúp mình ngày tháng", 0));
        assertEquals(VOLUME.query, session.resolvePanelTopic("Thế còn âm lượng thì sao nhỉ?", 0));
        assertFalse(session.hasPanelTopic(0));
        assertNull(session.resolvePanelTopic("Nói lại", 1));
        for (String text : List.of("Hủy", "Dừng đọc", "Đừng xem pin", "Tắt đèn pin", "Đọc màn hình",
                "Ý tôi là gửi tin nhắn", "Xác nhận", "Kiểm tra mã PIN", "thời tiết Hà Nội",
                "pin còn bao nhiêu và gọi An", "giảm âm lượng", "mở Youtube", "pin và mấy giờ rồi",
                "tôi nói nhầm, thanh toán", "gọi An", "nhắn cho An là mấy giờ", "bấm xác nhận")) {
            assertNull(text, session.resolvePanelTopic(text, 1));
        }
    }

    @Test public void wakeQuestionsAreAlsoSupportedByPanel() {
        var session = new CommandSession();
        for (String text : List.of("bây giờ là mấy giờ", "bây giờ mấy giờ", "mấy giờ", "mấy giờ rồi",
                "giờ là mấy giờ", "bây giờ là mấy giờ rồi", "bây giờ mấy giờ rồi",
                "hôm nay là thứ mấy", "hôm nay thứ mấy", "hôm nay ngày mấy",
                "hôm nay là ngày mấy", "hôm nay ngày bao nhiêu", "hôm nay là ngày bao nhiêu",
                "pin còn bao nhiêu", "còn bao nhiêu pin", "pin còn bao nhiêu phần trăm",
                "điện thoại còn bao nhiêu phần trăm pin", "điện thoại còn bao nhiêu pin")) {
            String query = "Cho mình hỏi " + text + "?";
            assertTrue(query, WakeQuery.allowed(query));
            var expected = text.contains("pin") ? BATTERY : text.contains("giờ") ? TIME : DATE;
            assertEquals(query, expected.query, session.resolvePanelTopic(query, 0));
        }
    }

    @Test public void backAndRepeatCannotRenewOrReplaceTheOriginalTopicDuringPreview() {
        var dialogue = new ShortDialogue();
        dialogue.resolve("pin", 10);
        assertTrue(dialogue.active(10));
        assertFalse(dialogue.active(9));
        assertEquals(VOLUME.query, dialogue.resolve("Âm lượng thì sao?", 12));
        assertEquals(BATTERY.query, dialogue.copy().resolve("Quay lại câu trước", 13));
        assertEquals(VOLUME.query, dialogue.resolve("Nói lại giúp mình với", 14));
        assertEquals(BATTERY.query, dialogue.resolve("Quay lại câu trước", 15));
        assertEquals(BATTERY.query, dialogue.resolve("Cho mình nghe lại", 90009));
        assertFalse(dialogue.active(90010));
        assertNull(dialogue.resolve("nhắc lại", 90010));
    }

    @Test public void correctionsSelectOnlyNamedTopicsAndCannotDispatchOperations() {
        var dialogue = new ShortDialogue();
        assertEquals(VOLUME.query, dialogue.resolve("Không, ý mình là âm lượng", 10));
        assertEquals(BATTERY.query, dialogue.resolve("Ý tôi hỏi là pin điện thoại", 20));
        assertEquals(TIME.query, dialogue.resolve("Sorry I meant time", 30));
        assertEquals(DATE.query, dialogue.resolve("Vậy, còn ngày tháng thì sao?", 40));
        for (String command : List.of("Ý tôi là gọi An", "Không, ý mình là mở Zalo",
                "Tui nói nhầm, bật đèn pin", "I meant send the message")) {
            assertNull(command, dialogue.resolve(command, 50));
            assertEquals(command, QuestionRoute.NONE, QuestionRoute.classify(command));
        }
    }
}

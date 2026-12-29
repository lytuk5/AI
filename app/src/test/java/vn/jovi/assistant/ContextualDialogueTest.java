package vn.jovi.assistant;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;
import static vn.jovi.assistant.ShortDialogue.Topic.*;

public class ContextualDialogueTest {
    @Test public void fixesAReadOnlyTopicUsingNamesOrWholeQuestions() {
        var d = new ShortDialogue();
        d.resolve("pin", 100);
        assertEquals(VOLUME.query, d.resolve("Không phải pin, mà là âm lượng", 110));
        assertEquals(TIME.query, d.resolve("Không, ý mình là bây giờ mấy giờ rồi?", 120));
        assertEquals(DATE.query, d.resolve("Không, tôi hỏi hôm nay thứ mấy cơ", 130));
        assertEquals(BATTERY.query, d.resolve("Y tui la pin con bao nhieu phan tram", 140));
        assertEquals(TIME.query, d.resolve("No, I meant the time", 150));
        assertEquals(VOLUME.query, d.resolve("Not the time, but the volume", 160));
        assertEquals(TIME.query, d.resolve("Trở lại câu hỏi trước nhé", 170));
        assertEquals(VOLUME.query, d.resolve("Quay lại chủ đề trước", 180));
    }

    @Test public void changesAndCorrectionsAreSafeForTheReadOnlyPanel() {
        var session = new CommandSession();
        assertEquals(TIME.query, session.resolvePanelTopic("Không phải pin mà là giờ", 1));
        assertEquals(DATE.query, session.resolvePanelTopic("Ý mình là hôm nay ngày mấy?", 2));
        for (String text : List.of("Không phải pin", "Không phải pin mà là pin",
                "Không phải pin mà là nhắn An", "Không, ý mình là gọi An",
                "Tôi hỏi nhầm, mở bài thứ hai", "Ý tôi là giảm âm lượng",
                "Ý tôi là pin rồi bật đèn", "Không, tôi hỏi mã PIN", "mở kết quả thứ ba",
                "Tìm nhạc thư giãn", "Nhỏ tiếng xuống một chút", "Not the date but open YouTube")) {
            assertNull(text, session.resolvePanelTopic(text, 10));
        }
        assertFalse(session.hasPanelTopic(11));
    }

    @Test public void repetitionsRetainOriginalDeadlineEvenAfterBacktracking() {
        var d = new ShortDialogue();
        d.resolve("pin", 100);
        assertEquals(BATTERY.query, d.resolve("Mình chưa nghe rõ, nhắc lại giúp mình với", 200));
        assertEquals(BATTERY.query, d.resolve("Thế còn lại bao nhiêu phần trăm vậy nhỉ?", 300));
        assertEquals(BATTERY.query, d.resolve("What percentage is that?", 350));
        assertEquals(VOLUME.query, d.resolve("Còn âm lượng ra sao?", 400));
        assertEquals(VOLUME.query, d.resolve("Vừa rồi bạn nói gì?", 500));
        assertEquals(BATTERY.query, d.resolve("Nói lại câu trước đi", 600));
        assertEquals(BATTERY.query, d.resolve("Could you repeat that please?", 90_099));
        assertNull(d.resolve("Bạn nhắc lại được không?", 90_100));
    }

    @Test public void newActionsCancelReplayAndPercentCannotGuessTheTopic() {
        var d = new ShortDialogue();
        for (String text : List.of("Mở YouTube", "Tìm nhạc thư giãn", "Mở bài thứ hai", "giảm âm lượng",
                "Hủy", "Gọi Bảo", "mã OTP 012345")) {
            d.resolve("pin", 100);
            d.resolve("mấy giờ rồi", 200);
            assertEquals(text, d.resolve(text, 300));
            assertFalse(d.active(301));
            assertNull(d.resolve("Quay lại câu trước", 302));
            assertNull(d.resolve("Mình nghe không rõ, nói lại đi", 303));
        }
        d.resolve("mấy giờ rồi", 400);
        assertNull(d.resolve("Còn lại mấy phần trăm?", 410));
        assertNull(d.resolve("What percentage?", 420));
    }
}

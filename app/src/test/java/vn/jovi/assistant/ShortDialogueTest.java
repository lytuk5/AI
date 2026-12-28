package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class ShortDialogueTest {
    @Test public void onlyReadOnlyTopicsCanBeReplayedOrCorrected() {
        var d = new ShortDialogue();
        d.resolve("kiểm tra pin", 100);
        assertTrue(DeviceInput.isBattery(d.resolve("Giờ thì sao?", 200)));
        assertEquals("âm lượng hiện tại", d.resolve("Còn âm lượng thì sao?", 300));
        assertEquals("âm lượng hiện tại", d.resolve("Mấy phần trăm?", 400));
        assertEquals("mấy giờ rồi", d.resolve("Ý mình là giờ", 500));
        assertEquals("hôm nay là thứ mấy", d.resolve("Nhầm rồi, ngày tháng", 600));
        assertNull(d.resolve("Ý tôi là gọi An", 700));
        assertNull(d.resolve("nhắc lại", 800));
    }

    @Test public void repeatDoesNotExtendLifetimeAndInterruptionClearsContext() {
        var d = new ShortDialogue();
        d.resolve("pin", 50);
        assertNotNull(d.resolve("nói lại", 90049));
        assertNull(d.resolve("nói lại", 90050));
        d.resolve("pin", 100);
        assertNull(d.resolve("nói lại", 99));
        for (String input : new String[]{"Gọi An", "Nhắn Hà là mấy giờ", "OTP 123456",
                "bật đèn pin", "mở YouTube", "giảm âm lượng", "hủy"}) {
            d.resolve("pin", 200);
            assertEquals(input, d.resolve(input, 300));
            assertNull(d.resolve("nhắc lại", 400));
        }
        d.resolve("pin", 500);
        d.clear();
        assertNull(d.resolve("bao nhiêu phần trăm?", 501));
        assertEquals("Còn ngày mai thì sao?", d.resolve("Còn ngày mai thì sao?", 502));
    }

    @Test public void keepDraftCaseAndPunctuationAndRejectNegatedRoutes() {
        assertEquals("Gọi Mẹ lúc 8h!", WorkspaceRequest.parse("Ghi chú: Gọi Mẹ lúc 8h!").draft());
        assertEquals("", WorkspaceRequest.parse("việc hôm nay").draft());
        assertEquals(WorkspaceRequest.Target.STUDY, WorkspaceRequest.parse("Phân tích ảnh").target());
        assertNull(WorkspaceRequest.parse("đừng mở sổ tay"));
        assertNull(WorkspaceRequest.parse("nhắn Hà là đọc tài liệu"));
        for (String input : new String[]{"Ghi chú mua quà?", "Việc hôm nay?", "Nói lại?", "Ý mình là gọi Hà?"}) {
            assertEquals(input, QuestionRoute.NONE, QuestionRoute.classify(input));
            assertFalse(input, IntentSuggestion.allowed(input));
        }
    }

    @Test public void colloquialQuestionsAndAmbiguousSuggestions() {
        assertEquals(QuestionRoute.INTRO, QuestionRoute.classify("Tên của bạn là gì?"));
        assertEquals(QuestionRoute.TIME, QuestionRoute.classify(NaturalPhrases.rewrite("Cho mình hỏi giờ là mấy giờ rồi vậy?")));
        assertEquals(QuestionRoute.DATE, QuestionRoute.classify(NaturalPhrases.rewrite("Bữa nay thứ mấy vậy?")));
        assertNull(LocalSuggestion.match("Pin hay âm lượng", true));
        assertNull(LocalSuggestion.match("Mình không muốn nghe nhạc chill", true));
        assertNull(new ShortDialogue().resolve("Còn cái đó thì sao?", 1));
        assertFalse(CommandSession.Confirmation.accepts("đồng ý nhưng đổi thành gọi An"));
    }
}

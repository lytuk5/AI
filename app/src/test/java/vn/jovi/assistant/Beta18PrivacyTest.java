package vn.jovi.assistant;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;
import static vn.jovi.assistant.MessageNotifications.*;

public class Beta18PrivacyTest {
    private static final String SOURCE = "\n\nNguồn: Hà Nội https://vi.wikipedia.org/?curid=12345678";

    @Test public void mixedSpokenAndWrittenCodesStayLocal() {
        for (String text : List.of("không chín 01 hai 34", "Mã một 2 ba tư", "one 23 four 56", "12 ba 456",
                "Mã mở khóa", "Backup code", "Mật mã", "2FA", "Mã dự phòng", "Cụm từ khôi phục",
                "Bearer random-character-string", "session_id=example", "content://example/path",
                "https://example.org/download?sig=sample", "Tên giả\u202e")) {
            assertTrue(text, SensitiveData.privateQuery(text));
            assertTrue(text, SensitiveData.privateAnswer(text));
            assertTrue(text, MessagePrivacy.protectedText(text));
            assertTrue(text, ScreenSafety.sensitiveText(text));
        }
    }

    @Test public void ordinaryDatesAndPublicTopicsStayAvailable() {
        assertFalse(SensitiveData.privateQuery("Pin còn 35 phần trăm"));
        assertFalse(MessagePrivacy.protectedText("Pin còn 35 phần trăm"));
        for (String text : List.of("Thời tiết ở TP.HCM", "Nam: 18:30", "Hẹn lúc 18:30",
                "Thứ năm 26/12/2026 lúc 18:30", "Hẹn ngày 26/12/2026", "Việt Nam năm 2026",
                "Mình đến lúc 7 giờ", "Họp lúc 8 giờ 30 phút")) {
            assertFalse(text, MessagePrivacy.protectedText(text));
            assertFalse(text, ScreenSafety.sensitiveText(text));
        }
    }

    @Test public void noSecretsBetweenConsecutiveBubblesOrFromSpokenCodes() {
        for (String text : List.of("một 2 ba 4", "one two three four", "1 hai 34", "một 2 3 tư năm"))
            assertTrue(text, MessagePrivacy.protectedText(text));
        for (var pair : List.of(List.of("Mã xác", "minh là BLUE"), List.of("Mật", "khẩu là BLUE"),
                List.of("090", "123 4567"), List.of("Mã mở khóa của bạn là gì?", "BLUE"))) {
            assertTrue(MessagePrivacy.protectedPair(pair.get(0), pair.get(1)));
            assertNull(formatThread("id", "SMS", "Lan", List.of(
                    new MessageNotifications.Turn(2, "Mai", pair.get(1)), new MessageNotifications.Turn(1, "Lan", pair.get(0)))));
        }
        assertTrue(MessagePrivacy.secretPrompt("Mã mở khóa của bạn là gì?"));
        assertTrue(MessagePrivacy.secretPrompt("What is the backup code?"));
        assertFalse(MessagePrivacy.protectedPair("Lúc mấy giờ?", "Hẹn lúc 8 giờ"));
    }

    @Test public void groupReplyNeedsTheReviewedConversationName() {
        assertTrue(reviewedConversation("Lan", false, null));
        assertTrue(reviewedConversation("Đồ án", true, new StringBuilder("Đồ án")));
        assertFalse(reviewedConversation("Lan", true, null));
        assertFalse(reviewedConversation("Lan", true, "Đồ án"));
        assertFalse(reviewedConversation("Lan", false, "Đồ án"));
        assertFalse(reviewedConversation("Mã dự phòng", true, "Mã dự phòng"));
        assertFalse(reviewedConversation(null, false, null));
    }

    @Test public void aGenericButtonCannotConfirmAnUnreviewedAction() {
        for (String text : List.of("Xác nhan", "Đồng y", "Thanh toan", "Đăng bài", "Đăng nhap",
                "Đặt hang", "Liên kết tài khoản", "Đăng ngay", "Publish", "verify"))
            assertTrue(text, ScreenSafety.restrictedClick(text));
        for (String id : List.of("android:id/button1", "app:id/buttonPositive", "app:id/dialog_positive_button"))
            assertTrue(id, ScreenSafety.restrictedNode("Tiếp", null, id));
        assertFalse(ScreenSafety.restrictedNode("Gợi ý", null, "app:id/suggestions"));
        assertFalse(ScreenSafety.restrictedNode("Hủy", null, "android:id/button2"));
    }

    @Test public void revalidateQuestionAndSourcedAnswerBeforeKeepingHistory() {
        String question = "Hà Nội ở đâu?";
        String answer = "Hà Nội thuộc Việt Nam." + SOURCE;
        assertTrue(QuestionResult.publicHistory(question, answer));
        for (String text : List.of("", "Mở máy ảnh", "Mật mã là gì?", "Mã đăng nhập là gì?", "Gọi Lan"))
            assertFalse(text, QuestionResult.publicHistory(text, answer));
        for (String text : List.of("Lỗi kết nối", "Mã dự phòng" + SOURCE, "Mật mã" + SOURCE,
                "Public\n\nSources: Reference https://example.org/?%2574oken=abc",
                "Public\n\nSources: Reference https://example.org/?sig=abc"))
            assertFalse(text, QuestionResult.publicHistory(question, text));
        assertFalse(QuestionResult.message("private sample").toString().contains("private sample"));
    }
}

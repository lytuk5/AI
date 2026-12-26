package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeminiQuestionTest {
    @Test public void recognizesSpokenQuestionsWithoutQuestionMarks() {
        for (String phrase : new String[]{
                "Jovi, tại sao bầu trời có màu xanh", "Thủ đô Việt Nam là gì",
                "Hôm nay trời có mưa không", "What is the capital of Vietnam",
                "tại sao lá cây màu xanh", "thu do viet nam la gi", "Cách làm bánh mì",
                "Jovi Jovi, giải thích trí tuệ nhân tạo", "What's the capital of Japan"
        }) {
            assertTrue(phrase, GeminiQuestion.isQuestion(phrase));
        }
    }

    @Test public void keepsImperativeCommandsAndEmptyTextOutOfGemini() {
        for (String phrase : new String[]{
                "Mở YouTube?", "Bấm Tìm kiếm", "Gửi đi?", "Reply with?", "Jovi", "?",
                "JoVi, Jovi, hủy?", "Làm ơn gọi Mai?", "Hãy nhập địa chỉ này?",
                "Soan tin nhan cho Mai?", "Can you send this?", "Tìm video AI là gì?",
                "Jovi Jovi, nhap xin chao?", "Vào YouTube?", "Please open Maps?", null
        }) {
            assertFalse(phrase, GeminiQuestion.isQuestion(phrase));
        }
    }

    @Test public void answersCommonQuestionsWithoutAnOnlineEndpoint() {
        assertEquals(QuestionRoute.HELP, QuestionRoute.classify("Jovi, bạn làm được gì?"));
        assertEquals(QuestionRoute.INTRO, QuestionRoute.classify("Bạn là ai"));
        assertEquals(QuestionRoute.INTRO, QuestionRoute.classify("Xin chào Jovi"));
        assertEquals(QuestionRoute.TIME, QuestionRoute.classify("Cho tôi biết bây giờ là mấy giờ rồi?"));
        assertEquals(QuestionRoute.DATE, QuestionRoute.classify("Hôm nay là thứ mấy"));
        assertEquals(QuestionRoute.DATE, QuestionRoute.classify("Hôm nay ngày bao nhiêu"));
        assertEquals(QuestionRoute.DATE, QuestionRoute.classify("What day is it?"));
        assertEquals(QuestionRoute.TIME, QuestionRoute.classify("What time is it?"));
        assertEquals(QuestionRoute.ONLINE, QuestionRoute.classify("Ở Tokyo bây giờ là mấy giờ?"));
        assertTrue(GeminiQuestion.isQuestion("Bạn làm được gì?"));
    }

    @Test public void keepsPotentialSecretsAndPersonalInformationOffline() {
        for (String phrase : new String[]{"Mã OTP của tôi là gì?", "mat khau cua toi la gi",
                "Hãy cho biết số tài khoản của tôi?", "What is my PIN?", "Where is my phone number?",
                "Số 0912 345 678 là ai?", "Địa chỉ của mình ở đâu?", "What is my address?",
                "Ai gửi tin nhắn cho tôi?", "Cho tôi biết email test@example.com của ai"}) {
            assertEquals(phrase, QuestionRoute.PRIVATE, QuestionRoute.classify(phrase));
            assertFalse(phrase, GeminiQuestion.isQuestion(phrase));
        }
        assertEquals(QuestionRoute.TOO_LONG, QuestionRoute.classify("a".repeat(1001)));
    }

    @Test public void stripsRepeatedWakeWordsWithoutChangingTheMessageBody() {
        assertEquals("Gửi cho Jovi?", CommandParser.stripWakeWord("  Jovi,  JOBY! Gửi cho Jovi? "));
        assertEquals("open youtube", CommandParser.appCommand("\u00a0Giô Vi, Jovi\u202fMỞ iu túp!"));
        assertEquals("jovian", CommandParser.command("Jovian"));
        assertEquals("", CommandParser.command(null));
    }

    @Test public void onlyPublicQuestionsUseTheNetworkEvenWithoutAnEndpoint() {
        assertFalse(GeminiQuestion.usesNetwork("Hôm nay là ngày mấy?"));
        assertFalse(GeminiQuestion.usesNetwork("Đọc tin nhắn?"));
        assertFalse(GeminiQuestion.usesNetwork("Mã OTP của tôi là gì?"));
        assertFalse(GeminiQuestion.usesNetwork("a".repeat(1001)));
        assertTrue(GeminiQuestion.usesNetwork("Tại sao trời mưa?"));
        assertTrue(GeminiQuestion.usesNetwork("Thời tiết ở Hà Nội"));
        assertFalse(GeminiQuestion.usesNetwork("Chặn cuộc gọi?"));
        assertFalse(GeminiQuestion.usesNetwork("Trả lời cuộc gọi?"));
        assertFalse(GeminiQuestion.usesNetwork("Tell me my recovery phrase?"));
        assertFalse(GeminiQuestion.usesNetwork("What is https://example.org/?"));
        assertEquals("Kết quả.", GeminiQuestion.spokenAnswer("Kết quả.\n\nNguồn: Wikipedia https://vi.wikipedia.org/"));
    }

    @Test public void mapsHttpErrorsWithoutReturningServerTextOrFollowingRedirects() {
        assertEquals(0, GeminiQuestion.errorForStatus(200));
        assertEquals(R.string.ai_timeout, GeminiQuestion.errorForStatus(408));
        assertEquals(R.string.ai_timeout, GeminiQuestion.errorForStatus(504));
        assertEquals(R.string.ai_question_too_long, GeminiQuestion.errorForStatus(413));
        assertEquals(R.string.ai_limited, GeminiQuestion.errorForStatus(429));
        assertEquals(R.string.ai_unavailable, GeminiQuestion.errorForStatus(503));
        assertEquals(R.string.ai_failed, GeminiQuestion.errorForStatus(302));
        assertEquals(R.string.ai_failed, GeminiQuestion.errorForStatus(500));
    }

    @Test public void cancelsOnlyOnACompleteUtterance() {
        assertTrue(CommandParser.isCancel(CommandParser.command("Jovi, hủy bỏ!")));
        assertFalse(CommandParser.isCancel(CommandParser.command("Trả lời là hủy bỏ")));
        assertFalse(GeminiQuestion.isQuestion("Never mind?"));
    }
}

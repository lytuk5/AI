package vn.jovi.assistant;

import org.junit.Test;

import java.util.Locale;

import static org.junit.Assert.*;

public final class SensitiveDataTest {
    @Test public void keepsPrivateContentOutOfSpeechScreensAndSearch() {
        for (String text : new String[]{
                "Mã kích hoạt 123456", "What is my current location?", "Mình bây giờ đang ở đâu?",
                "Mã kích hoạt",
                "Mã đăng nhập ABC",
                "Mã của bạn là 123456",
                "Mã thanh toán 3720",
                "Mã xác nhận",
                "Mã 123456 là gì?",
                "Mã 12 34",
                "Mã xá​c minh",
                "Mã OTP",
                "OTP1234",
                "Mã bảo mật: １２３４",
                "123456",
                "123 456",
                "١٢٣٤٥٦",
                "123-456",
                "Số tài khoản 123456789",
                "Số dư: 100.000 VND",
                "Tại sao số dư giảm?",
                "Chuyển khoản thành công 500000 đồng",
                "Số dư khả dụng",
                "Địa chỉ nhà tôi ở đâu?",
                "Tôi đang ở đâu?",
                "Vị trí hiện tại của mình",
                "Where am I?",
                "What is my home address?",
                "Activation code: 1234",
                "Your balance is $50",
                "Balance: 100 VND",
                "Security code",
                "account number",
                "Code: 1234",
                "một hai ba bốn năm sáu",
                "Giao dịch bằng thẻ 4111-1111-1111-1111",
                "O​TP 1234",
                "Your code is 12-34",
                "What is my bank account?",
                "Địa chỉ nhà mình là gì?",
                "Điện thoại ０９１２ ３４５ ６７８",
                "Tiền điện tháng này của tôi là bao nhiêu?",
                "Email t@e.io",
                "Số tài khoản",
                "Mã giao dịch",
                "Gửi đến 0912 345 678",
                "Mật khẩu",
                "What is my heart rate?",
                "Căn cước",
                "Where do I live?",
                "Cần mã xác nhận 27",
                "Check my steps",
                "Số bước của mình",
                "Ma kich hoat",
                "Mã đăng nhập",
                "Mã bảo mật",
                "Mã của tôi",
                "Password",
                "O T P",
                "What is my address?",
                "API_KEY",
                "Giải thích mã 1234",
                "Mã OTP gồm 4 số"
        }) {
            assertTrue(text, MessagePrivacy.protectedText("An QA. " + text));
            assertTrue(text, ScreenSafety.sensitiveText(text));
            assertEquals(text, QuestionRoute.PRIVATE, QuestionRoute.classify("Jovi, " + text));
            assertFalse(text, GeminiQuestion.usesNetwork(text));
        }
    }

    @Test public void checksFinalSearchTermAndCityBeforeRequest() throws Exception {
        // A null request would fail immediately if either method attempted I/O.
        for (String secret : new String[]{"Mã kích hoạt 123456", "123 456", "Địa chỉ nhà tôi",
                "test@example.org", "Tài khoản của tôi", "https://example.org/private"}) {
            assertNull(WebAnswers.wikipedia(null, secret, "vi"));
            assertNull(WebAnswers.forecast(null, secret, "vi", false, Locale.ROOT));
        }
    }

    @Test public void keepsOrdinaryMessagesAndPublicQueriesAvailable() {
        for (String text : new String[]{"An QA. Hẹn ở phòng A lúc 18 giờ",
                "Bình. Đừng quên ăn cơm nhé", "Tối nay có đi học không?", "Hẹn lúc 18:30", "Hẹn gặp ngày 26/12/2026 lúc 18:30",
                "Mình đến lúc 18 giờ nhé", "Tìm cà phê 2026", "Hẹn chiều 26 tháng 12", "@jovi hướng dẫn tập thể dục"}) {
            assertFalse(text, MessagePrivacy.protectedText(text));
            assertFalse(text, ScreenSafety.sensitiveText(text));
        }
        for (String question : new String[]{
                "Tại sao lá cây màu xanh?",
                "Ai là Trần Hưng Đạo?",
                "Ở Tokyo bây giờ là mấy giờ?",
                "Thời tiết Hà Nội ngày mai",
                "What is heart rate?",
                "Mặt trăng cách Trái Đất bao xa?",
                "What is the capital of Vietnam?",
                "What is sleep?",
                "What is a healthy blood pressure?",
                "Nhịp tim là gì?",
                "Pin điện thoại hoạt động thế nào?",
                "Có bao nhiêu tháng trong năm 2026?",
                "Địa chỉ Đại học Nguyễn Tất Thành ở đâu?",
                "What is a balance sheet?",
                "Làm thế nào để cải thiện giấc ngủ?",
                "Thời tiết Hồ Chí Minh",
                "Trí tuệ nhân tạo là gì?",
                "What is a business address?",
                "Tại sao trời mưa?",
                "What is the time in Tokyo?"
        }) {
            assertEquals(question, QuestionRoute.ONLINE, QuestionRoute.classify(question));
        }
        assertEquals(QuestionRoute.TIME, QuestionRoute.classify("Mấy giờ rồi?"));
        assertEquals(QuestionRoute.DATE, QuestionRoute.classify("Hôm nay ngày bao nhiêu?"));
    }

    @Test public void treatsFormattedAndHiddenCharactersConsistently() {
        for (String text : new String[]{"MÃ　KÍCH-HOẠT", "O.T.P", "Ｍã １２３４", "ma\u00a0xac\u200bthuc",
                "o\ufefftp", "Số dư khả dụng", "Số-tài-khoản", "Địa chỉ nhà tôi"}) {
            assertTrue(text, SensitiveData.privateQuery(text));
            assertTrue(text, MessagePrivacy.protectedText(text));
            assertTrue(text, ScreenSafety.sensitiveText(text));
        }
    }
}

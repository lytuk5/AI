package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public final class CityPrivacyTest {
    @Test public void cityAbbreviationsAreNotOtpLabels() {
        for (String text : new String[]{"Thời tiết ở TP.HCM?", "Thời tiết ở TP. Hồ Chí Minh",
                "thoi tiet o tp hcm", "Trời ở TP Đà Nẵng có mưa không?",
                "Nhiệt độ ở TP Hà Nội hôm nay?", "Nhiệt độ ở TP Huế?",
                "Thời tiết ở TP.HCM và ở TP Cần Thơ?", "Thời tiết ở TP.\u00a0HCM?"}) {
            assertFalse(text, SensitiveData.privateQuery(text));
            assertFalse(text, SensitiveData.privateAnswer(text));
            assertFalse(text, ScreenSafety.sensitiveText(text));
            assertFalse(text, MessagePrivacy.protectedText(text));
            assertEquals(text, QuestionRoute.ONLINE, QuestionRoute.classify(text));
        }
    }

    @Test public void aCityNeverHidesAnotherCredential() {
        for (String text : new String[]{"OTP HCM", "O T P HCM", "O.TP HCM", "O\u200bTP HCM",
                "O TP", "O TP 1234", "O TP ABCD", "O TP HCM123", "Mã O TP HCM",
                "Ở TP.HCM có OTP", "O TP HCM là 12-34", "１２３４ ở TP. Đà Nẵng",
                "ở TP Huế, mật khẩu", "ở TP Huế, 090/123/4567", "ở TP Hà Nội, a@b.vn",
                "ΟΤΡ 1234", "о\u200bтp ١٢٣٤", "0.T.P", "ＯＴＰ１２３４", "OTPAB12CD"}) {
            assertTrue(text, SensitiveData.privateQuery(text));
            assertTrue(text, SensitiveData.privateAnswer(text));
            assertTrue(text, ScreenSafety.sensitiveText(text));
            assertTrue(text, MessagePrivacy.protectedText(text));
            assertFalse(text, GeminiQuestion.usesNetwork("Thời tiết " + text + "?"));
        }
    }

    @Test public void splitNotificationsRecognizeLookalikeOtpPrompts() {
        assertTrue(MessagePrivacy.secretPrompt("Tin nhắn: ΟΤΡ là…"));
        assertTrue(MessagePrivacy.secretPrompt("Your 0.T.P is:"));
        assertFalse(MessagePrivacy.secretPrompt("Hẹn ở TP.HCM"));
    }
}

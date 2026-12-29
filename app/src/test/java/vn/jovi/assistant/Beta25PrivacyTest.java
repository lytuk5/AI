package vn.jovi.assistant;

import org.junit.Test;

import java.util.List;
import vn.jovi.assistant.MessageNotifications.Turn;

import static org.junit.Assert.*;

public final class Beta25PrivacyTest {
    @Test public void unusualSeparatorsAndSignedLinksAreNeverReadOrSent() {
        for (String value : List.of("090‑123‑4567", "٠٩٠•١٢٣•٤٥٦٧", "+84 (90) 123·4567",
                "12−34−56", "012‒345", "\"sessionId\":\"sample\"", "authToken=sample",
                "clientSecret = sample", "access-token:sample", "https://example.org/?x-goog-signature=sample",
                "https://example.org/?%74oken=sample", "https://example.org/?%2574oken=sample")) {
            assertTrue(value, SensitiveData.privateQuery(value));
            assertTrue(value, SensitiveData.privateAnswer(value));
            assertTrue(value, MessagePrivacy.protectedText(value));
            assertTrue(value, ScreenSafety.sensitiveText(value));
        }
        for (String value : List.of("12•34", "١٢‑٣٤", "1−2−3−4−5"))
            assertTrue(value, MessagePrivacy.protectedText(value));
        assertFalse(MessagePrivacy.protectedText("Tiến độ 75%"));
        assertFalse(MessagePrivacy.protectedText("https://example.org/?q=tr%E1%BB%9Di"));
    }

    @Test public void checkFragmentsBeforeAddingSpeakersOrReadingTheLastBubble() {
        for (var parts : List.of(List.of("O", "T", "P"), List.of("Mã", "xác", "minh"),
                List.of("090", "12", "3"), List.of("Mật", "kh", "ẩu là BLUE"))) {
            String previous = MessagePrivacy.appendContext(null, parts.get(0));
            previous = MessagePrivacy.appendContext(previous, parts.get(1));
            assertTrue(parts.toString(), MessagePrivacy.protectedPair(previous, parts.get(2)));
            assertNull(MessageNotifications.formatThread("id", "SMS", "Lan", List.of(
                    new Turn(2, "An", parts.get(1)), new Turn(1, "Lan", parts.get(0)),
                    new Turn(3, "Mai", parts.get(2)))));
        }
        assertTrue(MessagePrivacy.secretPrompt("Mật khẩu Wi-Fi là gì?"));
        assertTrue(MessagePrivacy.secretPrompt("Mật khẩu WiFi là gì?"));
        assertTrue(MessagePrivacy.secretPrompt("Mã truy cập của bạn là"));
        assertTrue(MessagePrivacy.secretPrompt("Your activation code is:"));
        String suffix = MessagePrivacy.appendContext("older", "a".repeat(3000));
        assertEquals(150, suffix.length());
        assertFalse(suffix.contains("older"));
        assertFalse(SensitiveData.privateQuery("Hẹn 18:30 ở TP.HCM"));
        assertFalse(MessagePrivacy.protectedText("Hẹn ngày 26/12/2026 ở TP.HCM"));
        assertTrue(MessagePrivacy.protectedText("Hẹn 18:30 ở TP.HCM, mã 1234"));
        assertTrue(MessagePrivacy.protectedText("O TP HCM 99:87"));
        assertNotNull(MessageNotifications.formatThread("id", "SMS", "Lan", List.of(
                new Turn(2, "An", "18:30"), new Turn(1, "Lan", "Mấy giờ?"),
                new Turn(3, "Mai", "Hẹn ở TP.HCM nhé"))));
    }

    @Test public void resourceNamesAndSpacedActionLabelsDoNotBypassManualConfirmation() {
        for (String id : List.of("btnsend", "actionconfirm", "buttonthanhtoan", "sendmessagebutton",
                "recoveryPhraseInput", "apiKeyField", "sessionIdEdit", "clientSecretInput"))
            assertTrue(id, ScreenSafety.restrictedNode("Tiếp", null, "app:id/" + id));
        for (String text : List.of("S.E.N.D", "X Á C N H Ậ N", "P A Y", "G Ử I"))
            assertTrue(text, ScreenSafety.restrictedClick(text));
        for (String text : List.of("Cuộc gọi", "Gợi ý", "Sender", "Call history"))
            assertFalse(text, ScreenSafety.restrictedClick(text));
        assertFalse(new MessageNotifications.Endpoint(null, "private-example").toString().contains("private-example"));
    }

    @Test public void sendingInSouthernVietnameseCannotAccidentallyApproveACall() {
        for (String phrase : List.of("Gởi đi", "goi di", "goi đi", "Gợi đi", "Gói đi", "Gọi dì", "Gửi đi", "Gửi SMS")) {
            assertFalse(phrase, Communication.confirms(false, CommandParser.command(phrase)));
        }
        for (String phrase : List.of("Gọi đi", "Gọi di", "Jovi, call now!")) {
            String command = CommandParser.command(phrase);
            assertTrue(phrase, Communication.confirms(false, command));
            assertFalse(phrase, Communication.confirmsSms(command));
        }
        for (String phrase : List.of("Gửi đi", "gui di", "gui đi", "send it", "Gửi SMS", "send SMS"))
            assertTrue(phrase, Communication.confirmsSms(CommandParser.command(phrase)));
        for (String phrase : List.of("Gùi đi", "Gửi dì", "Gửi SMS rồi gọi", "Không gửi đi"))
            assertFalse(phrase, Communication.confirmsSms(CommandParser.command(phrase)));
    }
}

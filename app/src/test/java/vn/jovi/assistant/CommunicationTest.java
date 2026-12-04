package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CommunicationTest {
    @Test public void incompleteRepliesRequireMoreInput() {
        for (String phrase : new String[]{
                "trả lời", "trả lời là", "trả lời tin nhắn", "Jovi, TRẢ LỜI TIN NHẮN LÀ.", "Reply with!"
        }) {
            assertTrue(phrase, Communication.isEmptyReply(CommandParser.command(phrase)));
        }
    }

    @Test public void repliesWithContentAreNotEmpty() {
        for (String phrase : new String[]{"TRẢ LỜI LÀ Tôi đang đến.", "Jovi, reply with On my way!"}) {
            assertFalse(phrase, Communication.isEmptyReply(CommandParser.command(phrase)));
        }
    }

    @Test public void confirmationMustMatchThePendingAction() {
        assertTrue(Communication.confirms(true, "gửi đi"));
        assertFalse(Communication.confirms(true, "gọi đi"));
        assertTrue(Communication.confirms(false, "gọi đi"));
        assertFalse(Communication.confirms(false, "gửi đi"));
        assertFalse(Communication.confirms(true, "hủy"));
        assertFalse(Communication.confirms(false, "hủy"));
    }
}

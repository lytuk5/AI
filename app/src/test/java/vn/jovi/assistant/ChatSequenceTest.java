package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class ChatSequenceTest {
    @Test public void openAndComposePinsTheAppWithoutLosingTheMessage() {
        for (String phrase : new String[]{"Mở Zalo rồi nhắn cho An là Chờ nhé!",
                "mo za lo, nhan tin cho An la Chờ nhé!", "Open Zalo and message An saying Chờ nhé!",
                "Jovi Jovi, mở ứng dụng Zalo, rồi soạn tin nhắn cho An: Chờ nhé!"}) {
            assertFalse(phrase, CommandSession.simpleLaunch(phrase));
            assertEquals(phrase, new MessageDraft(MessageDraft.Channel.ZALO, "An", "Chờ nhé!"),
                    MessageDraft.parse(phrase));
            assertTrue(phrase, Communication.handles(phrase));
        }
        assertEquals(MessageDraft.Channel.MESSENGER,
                MessageDraft.parse("Mở Messenger và nhắn cho Mai").channel());
    }

    @Test public void conflictsDoNotSwitchToSmsOrOpenAnApp() {
        for (String phrase : new String[]{"Mở Zalo rồi gửi SMS cho An là chào",
                "Mở Zalo rồi nhắn cho An qua Messenger là chào", "Mở Zalo rồi gọi An",
                "Mở Zalo rồi nhắn cho An là chào trên Telegram",
                "Mở Zalo rồi đừng nhắn cho An", "Mở Zalo và mở Messenger"}) {
            assertNull(phrase, MessageDraft.parse(phrase));
            assertFalse(phrase, CommandSession.simpleLaunch(phrase));
        }
        assertTrue(CommandSession.simpleLaunch("Mở Zalo"));
    }
}

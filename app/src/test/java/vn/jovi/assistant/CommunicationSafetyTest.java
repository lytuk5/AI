package vn.jovi.assistant;

import org.junit.Test;

import java.util.List;
import static org.junit.Assert.*;

public class CommunicationSafetyTest {
    @Test public void twoShortNumbersAreNeverCollapsedIntoOneDestination() {
        assertNull(MessageDraft.phone("1234567 7654321"));
        assertNull(MessageDraft.phone("1234567\t7654321"));
        assertEquals("", CallInput.numeric("1234567 7654321"));
        assertEquals("", CallInput.parse("Chặn số 1234567 7654321").number());
        assertEquals("+12025550100", MessageDraft.phone("+1 (202) 555-0100"));
        assertNull(MessageDraft.phone(null));
    }

    @Test public void contactChoiceWorksWithoutAccentsButCannotCombineTwoChoices() {
        assertEquals(0, Communication.choiceIndex("chon so mot"));
        assertEquals(3, Communication.choiceIndex("chọn số bon"));
        assertEquals(-1, Communication.choiceIndex("chon so hai hoac ba"));
    }

    @Test public void sensitiveBodyCannotHideBehindAnOrdinarySender() {
        for (var value : List.of("１２３４", "12\u200b34", "1 2 3 4 5", "5-6-7-8!", "\u202etên giả")) {
            assertTrue(value, MessagePrivacy.protectedText(value));
            assertNull(MessageNotifications.formatThread("chat", "App", "Lan",
                    List.of(new MessageNotifications.Turn(1, "Lan", value))));
        }
        assertFalse(MessagePrivacy.protectedText("Hẹn nhau 13:30"));
        assertFalse(MessagePrivacy.protectedText("Hội nghị năm 2026"));
    }

    @Test public void sensitiveLabelsMayBeSplitAcrossTurns() {
        assertTrue(MessagePrivacy.secretPrompt("Mai: Mã xác minh là…"));
        assertTrue(MessagePrivacy.secretPrompt("Ben: Your API key is:"));
        assertTrue(MessagePrivacy.secretPrompt("Mật kh\u200bẩu là"));
        assertFalse(MessagePrivacy.secretPrompt("Hẹn gặp cô Lan!"));
    }

    @Test public void diagnosticsDoNotRevealSubjectsOrRecipients() {
        String secret = "private-example-123456789";
        assertFalse(new MessageDraft(MessageDraft.Channel.SMS, secret, secret).toString().contains(secret));
        assertFalse(new MessageDraft.Edit(false, secret).toString().contains(secret));
        assertFalse(new CallInput(CallInput.Action.BLOCK, secret).toString().contains(secret));
        assertFalse(new MessageNotifications.SummaryChoice(secret, secret, 1, secret).toString().contains(secret));
        assertFalse(new MessageNotifications.Read(secret, secret, 1, secret, secret, secret, null)
                .toString().contains(secret));
        assertFalse(new MessageNotifications.ReplyTarget(secret, secret, 1, secret, secret, 1)
                .toString().contains(secret));
    }
}

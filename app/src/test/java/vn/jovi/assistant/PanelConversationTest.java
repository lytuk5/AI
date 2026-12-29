package vn.jovi.assistant;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;
import static vn.jovi.assistant.ShortDialogue.Topic.*;

public class PanelConversationTest {
    @Test public void percentagesAreReadFromTheLastRelevantTopicOnly() {
        var dialogue = new ShortDialogue();
        for (var topic : List.of(BATTERY, VOLUME)) {
            dialogue.resolve(topic.query, 50);
            for (String phrase : List.of("Còn bao nhiêu?", "Nãy bạn nói bao nhiêu ấy nhỉ?",
                    "Hồi nãy là bao nhiêu?", "Thế, còn lại bao nhiêu vậy?",
                    "How much was it again?", "Vậy còn bao nhiêu phần trăm vậy ta?")) {
                assertEquals(phrase, topic.query, dialogue.resolve(phrase, 150));
            }
            assertNull(dialogue.resolve("Còn bao nhiêu?", 90_050));
        }
        for (var topic : List.of(TIME, DATE)) {
            dialogue.resolve(topic.query, 50);
            assertNull(dialogue.resolve("Còn bao nhiêu?", 55));
            assertFalse(dialogue.active(56));
        }
        assertNull(dialogue.resolve("Bao nhiêu vậy?", 57));
    }

    @Test public void naturalCorrectionsAndRepeatsStayWithinTwoTopicIds() {
        var d = new ShortDialogue();
        d.resolve("pin", 100);
        assertEquals(BATTERY.query, d.resolve("Mình chưa nghe kịp", 110));
        assertEquals(BATTERY.query, d.resolve("Bạn nhắc lại giúp mình lần nữa nhé", 120));
        assertEquals(VOLUME.query, d.resolve("Tui muốn hỏi về âm lượng cơ", 130));
        assertEquals(BATTERY.query, d.resolve("Câu hỏi trước đó", 140));
        assertEquals(VOLUME.query, d.resolve("Nhắc lại câu trước nữa đi", 150));
        assertEquals(DATE.query, d.resolve("Khoan đã, ý mình là ngày tháng", 160));
        assertEquals(TIME.query, d.resolve("Giờ hiện tại thì sao ta?", 170));
        assertEquals(TIME.query, d.resolve("Sorry, I didn’t catch that.", 180));
        assertEquals(DATE.query, d.resolve("Quay lại câu trước", 190));
        assertEquals("Gọi Nam", d.resolve("Gọi Nam", 200));
        assertFalse(d.active(201));
    }

    @Test public void aCorrectionDuringSpeechNeedsAnExplicitReferenceAndOneSafeTopic() {
        assertEquals(VOLUME, ShortDialogue.spokenChange("Ý mình là âm lượng"));
        assertEquals(BATTERY, ShortDialogue.spokenChange("Khoan, ý mình là pin còn bao nhiêu?"));
        assertEquals(DATE, ShortDialogue.spokenChange("Khong y tui la ngay thang"));
        assertEquals(TIME, ShortDialogue.spokenChange("No, I meant the time."));
        assertEquals(TIME, ShortDialogue.spokenChange("Wait, I mean what time is it?"));
        assertTrue(ShortDialogue.changeStarted("ý mình"));
        assertNull(ShortDialogue.spokenChange("ý mình"));
        assertFalse(ShortDialogue.changeStarted("pin"));
        assertFalse(ShortDialogue.changeStarted(null));
        for (String phrase : List.of("pin", "mức pin", "Nhắc lại", "Nói tiếp",
                "Xác nhận", "Đồng ý", "Ý mình là xác nhận", "Ý mình là gọi cho An",
                "Đừng mở Zalo", "Ý mình là mở đèn pin", "Ý mình là âm lượng và pin",
                "Ý mình là giảm âm lượng", "Ý mình là pin rồi mở Zalo", "Ý mình là mã PIN",
                "Ý mình là mã OTP 123456", "Ý mình là pin 123456", "Ý mình là thôi",
                "I meant send a message", "I meant my PIN", "I meant battery and time",
                "I meant the time; call me", "I meant " + "time ".repeat(60))) {
            assertNull(phrase, ShortDialogue.spokenChange(phrase));
        }
    }

    @Test public void correctionsUseTheSameTwoTurnsAsQuestions() {
        var turns = new PanelFollowUp();
        assertFalse(turns.canCorrect());
        assertFalse(turns.consumeCorrection());
        turns.reset(true);
        assertTrue(turns.consumeCorrection());
        assertTrue(turns.begin(20));
        assertEquals(2, turns.currentTurn());
        assertFalse(turns.canCorrect());
        assertTrue(turns.finish(25));
        assertFalse(turns.consumeCorrection());
        assertFalse(turns.canBegin());
        assertEquals(0, turns.currentTurn());
        turns.reset(true);
        assertTrue(turns.consumeCorrection());
        assertTrue(turns.consumeCorrection());
        assertFalse(turns.consumeCorrection());
        assertFalse(turns.canBegin());
    }

    @Test public void revokingThePreferenceDropsResultsAndATapDoesNotPermitInterruption() {
        var turns = new PanelFollowUp();
        turns.reset(true);
        assertTrue(turns.begin(10));
        assertEquals(1, turns.currentTurn());
        assertFalse(turns.permitted(false));
        assertFalse(turns.finish(11));
        assertFalse(turns.canBegin());
        assertFalse(turns.consumeCorrection());
        turns.requestByTap();
        assertTrue(turns.permitted(false));
        assertFalse(turns.consumeCorrection());
        assertTrue(turns.begin(12));
        assertTrue(turns.finish(13));
        assertFalse(turns.consumeCorrection());
        turns.reset(false);
        assertFalse(turns.permitted(false));
        assertFalse(turns.begin(14));
    }

    @Test public void noPartialTranscriptExtendsTheExistingWindow() {
        var w = new PanelInterrupt.Window(100);
        assertFalse(w.beginChange(99));
        assertFalse(w.changing());
        assertTrue(w.beginChange(200));
        assertTrue(w.changing());
        long grace = w.left(200);
        assertTrue(grace > 0 && grace <= 2_500L);
        assertEquals(0, w.left(199));
        assertFalse(w.beginChange(2_000));
        assertEquals(0, w.left(200 + grace));
        var last = new PanelInterrupt.Window(0);
        assertTrue(last.beginChange(PanelInterrupt.LIMIT_MS - 1));
        assertEquals(1, last.left(PanelInterrupt.LIMIT_MS - 1));
        assertEquals(0, last.left(PanelInterrupt.LIMIT_MS));
        assertFalse(new PanelInterrupt.Window(0).beginChange(PanelInterrupt.LIMIT_MS));
    }

    @Test public void naturalStopsAreWholePhrasesAndEchoIsRejected() {
        for (String phrase : List.of("Dừng!", "Ngừng nói", "Dừng lại nhé!", "Thôi, đừng đọc nữa",
                "Đủ rồi, cảm ơn", "Please stop reading.", "That’s enough.")) {
            assertTrue(phrase, PanelInterrupt.stop(phrase));
            assertFalse(phrase, PanelInterrupt.safeAnswer("Hãy nói “" + phrase + "”"));
        }
        for (String phrase : List.of("Đúng", "Dùng", "Đúng rồi", "Đừng dừng", "Không dừng lại",
                "Dừng video", "Gửi An dừng ngay", "Stop and call An", "Không phải dừng lại")) {
            assertFalse(phrase, PanelInterrupt.stop(phrase));
        }
        for (String phrase : List.of("Cảm ơn nhé", "Đủ rồi, cảm ơn!", "Thôi không hỏi nữa", "All done.")) {
            assertTrue(phrase, PanelFollowUp.endsConversation(phrase));
        }
        assertFalse(PanelFollowUp.endsConversation("Cảm ơn nhé rồi nhắn An"));
        assertFalse(PanelFollowUp.dismisses("Cảm ơn nhé"));
    }

    @Test public void aHesitationBeforeCorrectionDoesNotTriggerAnEarlyStop() {
        assertFalse(PanelInterrupt.stop("Khoan đã", false));
        assertFalse(PanelInterrupt.stop("Dừng", false));
        assertTrue(PanelInterrupt.stop("Khoan đã", true));
        assertTrue(PanelInterrupt.stop("Dừng lại", false));
        assertEquals(TIME, ShortDialogue.spokenChange("Khoan đã, ý mình là giờ"));
        assertFalse(PanelInterrupt.safeAnswer("Hãy nói “Ý mình là giờ”"));
        assertFalse(PanelInterrupt.safeAnswer("You can say I meant volume."));
        assertTrue(PanelInterrupt.safeAnswer("Bây giờ là tám giờ hai mươi."));
    }

    @Test public void openEndedQuestionsAndDictatedTextRemainUnchanged() {
        var d = new ShortDialogue();
        for (String text : List.of("Tôi muốn hỏi về vật lý?", "Tui hỏi về toán học",
                "Nhắn Lan là cảm ơn bạn", "Ghi chú: khoan đã, ý mình là giờ")) {
            d.resolve("pin", 10);
            assertEquals(text, d.resolve(text, 25));
            assertFalse(d.active(26));
        }
    }

    @Test public void conversationalPhrasingStillNeedsAnEntireTopic() {
        var session = new CommandSession();
        assertEquals(TIME.query, session.resolvePanelTopic("Vậy còn giờ thì sao ta?", 10));
        assertEquals(VOLUME.query, session.resolvePanelTopic("Âm lượng loa thì thế nào nhỉ?", 11));
        assertEquals(DATE.query, session.resolvePanelTopic("Còn ngày tháng thì sao hả?", 12));
        assertEquals(BATTERY.query, session.resolvePanelTopic("Thế, còn pin nữa thì sao?", 13));
        assertNull(session.resolvePanelTopic("Còn chỉnh âm lượng loa thì sao ta?", 14));
        assertNull(session.resolvePanelTopic("Thế còn gọi An nữa thì sao?", 15));
        assertFalse(session.hasPanelTopic(16));
    }

    @Test public void aPendingConfirmationIsIsolatedFromTopicCorrections() {
        var gate = new CommandSession.Confirmation();
        gate.request("open", 500L, command -> fail(command));
        assertFalse(PanelInterrupt.mayBegin(true, gate.pending(), false, false, false, "Pin còn 42%."));
        assertFalse(gate.consume("Ý mình là âm lượng", 700L));
        assertFalse(gate.consume("Xác nhận", 720L));
        assertFalse(gate.pending());
    }
}

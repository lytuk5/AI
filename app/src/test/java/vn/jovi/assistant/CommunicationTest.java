package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.fail;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class CommunicationTest {
    @Test public void freshCommunicationCommandsNeverInterceptAnIncomingCall() {
        for (String phrase : new String[]{"Trả lời cuộc gọi", "Trả lời điện thoại đi", "Tra loi cuoc goi",
                "Answer the call", "Mở điện thoại", "Đọc tin nhắn", "Gửi đi", "Mở bản nháp"}) {
            assertFalse(phrase, Communication.handles(phrase));
        }
        for (String phrase : new String[]{"Jovi, trả lời là Hẹn mai!", "Tra loi tin nhan",
                "Goi cho Mai", "Nhắn tin cho Mai", "Soan tin nhan tren Zalo", "Gui SMS cho Mai la Chao!"}) {
            assertTrue(phrase, Communication.handles(phrase));
        }
        assertFalse(new Communication().hasPending());
    }

    @Test public void directSmsNeedsAnExplicitSendPhrase() {
        for (String phrase : new String[]{"Gửi đi!", "Gửi SMS", "gui di", "send it", "send SMS"}) {
            assertTrue(phrase, MessageDraft.confirmsSend(CommandParser.command(phrase)));
            assertFalse(phrase, MessageDraft.confirmsDraft(CommandParser.command(phrase)));
        }
        for (String phrase : new String[]{"Xác nhận", "đồng ý", "không gửi đi", "gửi đi rồi gọi", "gửi",
                "confirm", "gọi đi", "no", "đừng gửi", "cancel", "mở bản nháp", "open draft"}) {
            assertFalse(phrase, MessageDraft.confirmsSend(CommandParser.command(phrase)));
        }
        assertFalse(MessageDraft.validBody("Đi chơi\u202e?"));
        assertFalse(MessageDraft.validBody("Đi chơi\nGửi đi"));
    }

    @Test public void bankAndCodeNotificationsAreSkippedEvenWithoutAccents() {
        for (String text : new String[]{"VCB. Báo có", "Ma xac thuc cua ban", "Mã xác nhận", "Mã OTP",
                "VÍ MOMO", "MBBank", "Your security code", "Mã đăng nhập", "BIDV. Nạp tiền",
                "Tên ngân hàng", "Mã \u200Bxác minh", "Xác nhận biến động số dư"}) {
            assertTrue(text, MessagePrivacy.protectedText(text));
        }
        assertFalse(MessagePrivacy.protectedText("An. Gặp nhau lúc 7 giờ nhé!"));
    }

    @Test public void replyTargetExpiresAfterTwoMinutes() {
        assertTrue(MessagePrivacy.fresh(120000L, 1L));
        assertFalse(MessagePrivacy.fresh(120001L, 1L));
        assertFalse(MessagePrivacy.fresh(0L, 1L));
    }

    @Test public void smsRequiresTheReviewedSimAndNumberOfParts() {
        var plan = new MessageSms.Plan(4, 3);
        assertTrue(plan.matches(4, 3));
        assertFalse(plan.matches(5, 3));
        assertFalse(plan.matches(4, 4));
        assertFalse(new MessageSms.Plan(-1, 3).matches(-1, 3));
        assertFalse(new MessageSms.Plan(4, 0).matches(4, 0));
    }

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

    @Test public void parsesSmsWithoutChangingDictatedText() {
        var draft = MessageDraft.parse("Jovi, NHẮN TIN cho Mai là Tôi sẽ đến lúc 17:30!");
        assertEquals(MessageDraft.Channel.SMS, draft.channel());
        assertEquals("Mai", draft.recipient());
        assertEquals("Tôi sẽ đến lúc 17:30!", draft.body());
        assertEquals("Đây là ví dụ.", MessageDraft.parse("Gửi SMS cho Nam, nội dung là Đây là ví dụ.").body());
        assertEquals("Are you here?", MessageDraft.parse("Text Amy saying Are you here?").body());
        assertEquals("Chào!", MessageDraft.parse("Soạn tin nhắn cho Linh: Chào!").body());
        assertEquals("", MessageDraft.parse("Nhắn cho Mai").body());
        assertEquals("", MessageDraft.parse("Soạn tin nhắn").recipient());
    }

    @Test public void draftCommandsDoNotShadowRepliesOrOrdinaryCommands() {
        for (String phrase : new String[]{"Trả lời là Tôi đang trên đường", "Gửi đi", "Gọi cho Mai",
                "Mở ứng dụng tin nhắn", "Messages", "Tôi có tin nhắn mới không?"}) {
            assertNull(phrase, MessageDraft.parse(phrase));
        }
    }

    @Test public void singleNumbersCanBeSpokenOrFormatted() {
        var draft = MessageDraft.parse("Nhắn cho số 090 123 4567 là Mai nhé.");
        assertEquals("0901234567", MessageDraft.phone(draft.recipient()));
        assertEquals("+84901234567", MessageDraft.phone("+84 (90) 123-4567"));
        assertEquals("0901234567", MessageDraft.phone("không chín không một hai ba bốn năm sáu bảy"));
        assertEquals("0901234567", MessageDraft.phone("zero nine zero one two three four five six seven"));
        assertTrue(MessageDraft.validName("Ba"));
        assertNull(MessageDraft.phone("Ba"));
        for (String unsafe : new String[]{"123", "0901234567;1234567", "*100#", "0901234567?body=hi",
                "0901234567,0912345678", "0901234567 0912345678", "0901234567;ext=3", "09+01234567"}) {
            assertNull(unsafe, MessageDraft.phone(unsafe));
            assertFalse(unsafe, MessageDraft.validName(unsafe));
        }
    }

    @Test public void explicitThirdPartySharesDoNotInferARecipient() {
        var draft = MessageDraft.parse("Soạn tin nhắn trên Zalo là Tớ đến rồi!");
        assertEquals(MessageDraft.Channel.ZALO, draft.channel());
        assertEquals("Tớ đến rồi!", draft.body());
        assertEquals("", draft.recipient());
        assertEquals(MessageDraft.Channel.WHATSAPP, MessageDraft.parse("Compose a message on WhatsApp").channel());
        assertEquals(MessageDraft.Channel.MESSENGER, MessageDraft.parse("Nhắn qua Messenger").channel());
        assertEquals(MessageDraft.Channel.TELEGRAM, MessageDraft.parse("Nhắn qua Telegram").channel());
        assertEquals(MessageDraft.Channel.SIGNAL, MessageDraft.parse("Soạn tin trên Signal").channel());
        assertEquals(MessageDraft.Channel.VIBER, MessageDraft.parse("Soan tin tren Viber").channel());
        assertFalse(MessageDraft.validName("An và Mai"));
        assertFalse(MessageDraft.validName("Signal cho Nam"));
        assertEquals(MessageDraft.Channel.ZALO, MessageDraft.parse("Nhắn cho Mai qua Zalo là Tớ đến rồi").channel());
        assertEquals(MessageDraft.Channel.MESSENGER, MessageDraft.parse("Nhắn Messenger cho Mai").channel());
    }

    @Test public void confirmationIsDistinctAndTheBodyIsBounded() {
        assertTrue(MessageDraft.confirmsDraft(CommandParser.command("Mở bản nháp!")));
        assertTrue(MessageDraft.confirmsDraft("open draft"));
        for (String command : new String[]{"gửi đi", "gọi đi", "xác nhận", "send it", "hủy", "mở nháp rồi gửi"}) {
            assertFalse(MessageDraft.confirmsDraft(command));
        }
        assertFalse(MessageDraft.validBody("   "));
        assertTrue(MessageDraft.validBody("a".repeat(180)));
        assertFalse(MessageDraft.validBody("a".repeat(181)));
    }

    @Test public void turnIsConsumedOnlyOnceAndCanChainToNextPrompt() {
        var turn = new Communication.Turn();
        var replies = new java.util.ArrayList<String>();
        turn.start(1000, name -> {
            replies.add(name);
            turn.start(2000, replies::add);
        });
        assertTrue(turn.answer(2000, "Mai"));
        assertTrue(turn.active());
        assertTrue(turn.answer(3000, "Jovi, vẫn giữ cả câu này."));
        assertFalse(turn.active());
        assertFalse(turn.answer(4000, "Gửi đi"));
        assertEquals(java.util.Arrays.asList("Mai", "Jovi, vẫn giữ cả câu này."), replies);
    }

    @Test public void cancelledExpiredOrDismissedTurnCannotBeReplayed() {
        var turn = new Communication.Turn();
        for (String command : new String[]{"Jovi, Hủy.", "Huỷ", "Dừng", "Cancel!"}) {
            turn.start(0, ignored -> fail("Cancelled step ran"));
            assertFalse(turn.answer(100, command));
            assertFalse(turn.active());
            assertFalse(turn.answer(101, "Mở bản nháp"));
        }
        turn.start(100, ignored -> fail("Time predates the question"));
        assertFalse(turn.answer(99, "Gửi đi"));
        turn.start(100, ignored -> fail("Expired step ran"));
        assertFalse(turn.answer(45100, "Mở bản nháp"));
        assertFalse(turn.active());
        turn.start(100, ignored -> fail("Dismissed step ran"));
        turn.clear();
        assertFalse(turn.answer(101, "Gọi đi"));
    }

    @Test public void ordinalChoiceIsExplicitAndBounded() {
        assertEquals(0, Communication.choiceIndex("chọn số một"));
        assertEquals(1, Communication.choiceIndex("chọn số 2"));
        assertEquals(4, Communication.choiceIndex("choose number five"));
        assertEquals(-1, Communication.choiceIndex("6"));
        assertEquals(-1, Communication.choiceIndex("2 hay 3"));
    }

    @Test public void namedRepliesCannotReuseThePreviousConversation() {
        for (String phrase : new String[]{"Trả lời cho Bình là được", "tra loi cho Binh la duoc",
                "TRẢ LỜI LẠI CHO BÌNH", "trả lời tin nhắn của Bình", "Trả lời Bình là đến rồi",
                "Trả lời qua Zalo là OK", "reply to John with Hello", "cho Bình là được",
                "Trả lời tin nhắn cho An: Ok", "Jovi, trả lời lại cho An là ok",
                "Trả lời: cho Bình là được", "Trả lời, cho Bình là được", "trả lời với An là ok",
                "Tra loi tin nhan cua Binh", "Trả lời đổi người nhận thành Bình"}) {
            assertNull(phrase, Communication.replyBody(phrase));
        }
        assertEquals("cho Bình mượn sách nhé", Communication.replyBody("Trả lời là cho Bình mượn sách nhé"));
        assertEquals("Cho Bình mượn sách!", Communication.replyBody("Tra loi la Cho Bình mượn sách!"));
        assertEquals("On my way!", Communication.replyBody("Reply with On my way!"));
        assertEquals("On my way!", Communication.replyBody("Reply On my way!"));
        assertEquals("Tôi đến rồi.", Communication.replyBody("Trả lời: Tôi đến rồi."));
        assertEquals("Tôi đang đến!", Communication.replyBody("Trả lời Tôi đang đến!"));
        assertEquals("", Communication.replyBody("Jovi, trả lời tin nhắn"));
    }

    @Test public void onlyAnActionSpecificConfirmationCanSendOrCall() {
        for (String phrase : new String[]{"confirm", "xac nhan", "xác nhận", "không gửi đi",
                "hủy", "sửa thành gửi đi", "gọi đi rồi gửi đi", "gửi đi và gọi"}) {
            assertFalse(phrase, Communication.confirms(true, phrase));
            assertFalse(phrase, Communication.confirms(false, phrase));
        }
        assertTrue(Communication.confirms(true, "send it"));
        assertTrue(Communication.confirms(false, "call now"));
    }

    @Test public void aNamedAppKeepsTheNameForManualSelectionOnly() {
        for (String phrase : new String[]{"Nhắn cho An trên Zalo là Đợi nhé!",
                "nhan tin cho An tren Zalo la Đợi nhé!", "Nhắn qua Zalo cho An là Đợi nhé!",
                "nhan cho An qua za lo la Đợi nhé!", "Nhắn Zalo cho An: Đợi nhé!",
                "Message An on Zalo saying Đợi nhé!", "Nhắn tin bằng Zalo cho An là Đợi nhé!"}) {
            var draft = MessageDraft.parse(phrase);
            assertEquals(phrase, MessageDraft.Channel.ZALO, draft.channel());
            assertEquals(phrase, "An", draft.recipient());
            assertEquals(phrase, "Đợi nhé!", draft.body());
            assertFalse(phrase, draft.ambiguousChannel());
        }
        var messenger = MessageDraft.parse("Nhắn Messenger cho Mai");
        assertEquals(MessageDraft.Channel.MESSENGER, messenger.channel());
        assertEquals("Mai", messenger.recipient());
        assertEquals("", messenger.body());
        assertEquals("18:30", MessageDraft.parse("Nhắn qua Zalo: 18:30").body());
        assertEquals("Zalo", MessageDraft.parse("Nhắn cho Mai là Zalo").body());
        assertNull(MessageDraft.parse("nhan cuoc goi den"));
    }

    @Test public void rejectConflictingChannelsAndMultiRecipientInputs() {
        for (String phrase : new String[]{"Nhắn cho An trên Zalo qua Messenger là đợi nhé",
                "Nhắn cho An qua ứng dụng khác là đợi nhé", "Nhắn cho An là đợi nhé trên Zalo",
                "Gửi SMS qua Zalo cho An là chào", "SMS to Amy on WhatsApp saying Hello"}) {
            assertTrue(phrase, MessageDraft.parse(phrase).ambiguousChannel());
        }
        for (String recipient : new String[]{"An qua Zalo", "An bằng Messenger", "An on WhatsApp",
                "Binh qua ung dung khac", "An va Binh", "An hoặc Bình", "An và Bình"}) {
            assertFalse(recipient, MessageDraft.validName(recipient));
        }
        assertTrue(MessageDraft.hasAppHint("An bằng Zalo"));
        assertTrue(MessageDraft.hasAppHint("0901234567 qua Zalo"));
    }

    @Test public void editsReplaceOneFieldAndNeverDoubleAsApproval() {
        var original = MessageDraft.parse("Nhắn cho An trên Zalo là Hẹn 10h.");
        var newBody = MessageDraft.edit("Sửa thành Trễ 10 phút!").applyTo(original);
        assertEquals(new MessageDraft(MessageDraft.Channel.ZALO, "An", "Trễ 10 phút!"), newBody);
        var changedName = MessageDraft.edit("Đổi người nhận thành Bình").applyTo(newBody);
        assertEquals(new MessageDraft(MessageDraft.Channel.ZALO, "Bình", "Trễ 10 phút!"), changedName);
        var awaitingBody = MessageDraft.parse("Nhắn tin cho 2025550147");
        var changed = MessageDraft.edit("doi nguoi nhan thanh 2025550148").applyTo(awaitingBody);
        assertEquals(new MessageDraft(MessageDraft.Channel.SMS, "2025550148", ""), changed);
        assertEquals("Gửi đi", MessageDraft.edit("Sửa thành Gửi đi").applyTo(changed).body());
        assertFalse(MessageDraft.confirmsSend(CommandParser.command("Sửa thành Gửi đi")));
        assertEquals("Mai", MessageDraft.edit("change recipient to Mai").value());
        assertEquals("OK", MessageDraft.edit("change message to OK").value());
        assertEquals("", MessageDraft.edit("Đổi người nhận").value());
        assertNull(MessageDraft.edit("Gửi đi"));
        assertNull(MessageDraft.edit("Đổi lịch hẹn nhé"));
    }
}

package vn.jovi.assistant;

import org.junit.Test;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/** Runs against pure routing, microphone and speech checks. No real calls or messages. */
public class VoiceSafetyRegressionTest {
    private static final List<String> ACTIONS = List.of(
            "mở YouTube", "mở ứng dụng Zalo", "vào Facebook", "bật đèn pin", "tắt đèn pin",
            "tăng âm lượng", "giảm độ sáng", "hẹn giờ hai phút", "đặt báo thức bảy giờ",
            "đọc màn hình", "gọi Hà", "nhắn tin cho Mẹ", "gửi đi", "xác nhận");

    @Test public void negativeAlternativesNeverAuthorizeAnAction() {
        for (String action : ACTIONS) {
            for (String prefix : List.of("đừng", "không", "không phải", "chớ", "hổng", "hông",
                    "khoan", "khỏi", "thôi", "làm ơn đừng", "Jovi, đừng", "khong", "huy")) {
                String alternative = Normalizer.normalize(prefix + " " + action, Normalizer.Form.NFD);
                expectReview(action, alternative);
                assertFalse(alternative, SpeechCommandPolicy.localQuestion(alternative));
                assertFalse(alternative, WakeQuery.allowed(alternative));
                assertNull(alternative, WakeLaunch.target(alternative));
                assertFalse(alternative, CommandSession.Confirmation.accepts(alternative));
            }
        }
    }

    @Test public void cancellationWinsOverAnyHigherScoringCommand() {
        for (String cancellation : List.of("Jovi, hủy bỏ đi!", "Thôi", "thôi, bỏ qua", "Không cần nữa",
                "dừng lại", "Hủy thao tác này", "ngưng", "stop now", "cancel", "never mind")) {
            assertTrue(cancellation, CommandParser.isCancel(CommandParser.command(cancellation)));
            assertTrue(cancellation, SpeechCommandPolicy.reliable(cancellation, new double[]{.01}));
            for (String action : ACTIONS) {
                assertFalse(cancellation, SpeechCommandPolicy.reviewDisagreement(cancellation, action));
                assertEquals(cancellation, VoiceInput.firstPhrase(List.of(cancellation, action), new float[]{.01f, 1f}));
                assertFalse(cancellation, SpeechCommandPolicy.shouldReview(cancellation, new double[]{.01}, "mở youtube",
                        new double[]{1, 1}));
            }
        }
    }

    @Test public void zeroOrWeakEvidenceCannotPromoteTheSecondHypothesis() {
        for (String action : ACTIONS) {
            for (double score : new double[]{0, .01, .19, Double.NaN, Double.POSITIVE_INFINITY, 1.01, -.1}) {
                assertFalse(action, SpeechCommandPolicy.reliable(action, new double[]{score, .99, .99}));
                assertNull(action, VoiceInput.firstPhrase(Arrays.asList(null, " ", action, "mở YouTube"),
                        new float[]{1, 1, (float) score, 1}));
            }
            assertFalse(action, SpeechCommandPolicy.reliable(action, new double[0]));
            assertFalse(action, SpeechCommandPolicy.reliable(action + " [unk]", new double[]{1, 1, 1}));
        }
    }

    @Test public void aRevisedApprovalIsConsumedOnceAndCannotBeReplayed() {
        var gate = new CommandSession.Confirmation();
        var executed = new ArrayList<String>();
        for (String possiblyHeard : List.of("xác nhận", "xac nhan", "đồng ý", "dong y", "đúng rồi", "thực hiện",
                "confirm", "yes", "do it")) {
            assertTrue(possiblyHeard, CommandSession.Confirmation.accepts(possiblyHeard));
            for (String correction : List.of(" à không", " thôi hủy", " không phải", " khoan đã",
                    " nhưng đừng gửi", " hổng làm", " no", " cancel")) {
                String actual = possiblyHeard + correction;
                expectReview(possiblyHeard, actual);
                gate.request("đọc màn hình", 1_000, executed::add);
                assertFalse(actual, gate.consume(actual, 1_500));
                assertFalse(actual, gate.pending());
                assertFalse(actual, gate.consume(possiblyHeard, 1_501));
                assertTrue(actual, executed.isEmpty());
            }
        }
    }

    @Test public void dispatchApprovalIsBoundToTheRightOperation() {
        for (String approval : List.of("gọi đi", "gửi đi", "gửi sms", "call now", "send it", "send sms")) {
            String command = CommandParser.command(approval);
            assertTrue(approval, Communication.confirms(false, command) ^ Communication.confirmsSms(command));
            assertFalse(approval, CommandSession.Confirmation.accepts(approval));
            for (String edited : List.of("đừng " + approval, "hổng " + approval, approval + " thôi",
                    approval + " à không", approval + " sau", approval + " rồi gọi Hà")) {
                String raw = CommandParser.command(edited);
                assertFalse(edited, Communication.confirms(false, raw));
                assertFalse(edited, Communication.confirmsSms(raw));
                assertFalse(edited, MessageDraft.confirmsSend(raw));
                assertNull(edited, WakeLaunch.target(raw));
                assertFalse(edited, SpeechCommandPolicy.localQuestion(raw));
            }
        }
    }

    @Test public void nameTonesAndNumbersAreMaterialEvenWithLowPunctuation() {
        for (String verb : List.of("gọi ", "nhắn ", "nhắn cho ", "nhắn tin cho ", "gửi tin nhắn cho ")) {
            for (String[] pair : new String[][]{{"Hà", "Hạ"}, {"Tuấn", "Tuân"}, {"Thủy", "Thụy"},
                    {"Hải", "Hai"}, {"0912345678", "0912345679"}}) {
                expectReview(verb + pair[0], verb + pair[1]);
            }
            String same = Normalizer.normalize("Jovi, " + verb + "Hà!", Normalizer.Form.NFD);
            assertFalse(same, SpeechCommandPolicy.reviewDisagreement(verb + "Hà", same));
        }
    }

    @Test public void negatedTextCannotBecomeAnEditableVoskActionHint() {
        for (String words : List.of("đừng mở youtube", "không mở", "hủy", "bỏ qua", "hổng mở", "khoan mở",
                "khỏi mở", "hông mở", "chớ mở", "đừng bật đèn", "đừng gọi mẹ", "nhắn mẹ",
                "xác nhận", "đồng ý", "bật [unk]", "tin 1234", "hẹn giờ hai phút à không")) {
            for (String hint : List.of("mở youtube", "mở gia lô", "bật đèn pin", "hẹn giờ hai phút")) {
                double[] scores = new double[hint.split(" ").length];
                Arrays.fill(scores, .99);
                assertFalse(words + " -> " + hint,
                        SpeechCommandPolicy.shouldReview(words, new double[]{.10}, hint, scores));
            }
        }
    }

    @Test public void userCanResumeAfterAnApparentlyCompleteCommandAndCancelIt() {
        for (int delayMs : new int[]{1400, 1700, 1950, 2700}) {
            var turn = new VietnameseSpeech(delayMs);
            int pause = VietnameseSpeech.RATE * delayMs / 1000;
            short[] silence = new short[pause];
            short[] voice = new short[4800];
            Arrays.fill(voice, (short) 800);
            turn.append(silence, 3200);
            for (int word = 0; word < 3; word++) {
                int prior = turn.revision();
                turn.append(voice, voice.length);
                assertTrue(turn.revision() > prior);
                assertFalse(turn.canDecode());
                turn.append(silence, word < 2 ? pause - 160 : pause - 1);
                assertTrue(turn.canDecode());
                assertFalse(turn.canSuggest(true, true));
                assertThrows(IllegalStateException.class, () -> turn.feed(null, null));
            }
            turn.append(silence, 1);
            assertTrue(turn.ended());
            turn.append(new short[18 * VietnameseSpeech.RATE], 18 * VietnameseSpeech.RATE);
            assertFalse(turn.ended());
            assertFalse(turn.canDecode());
            assertFalse(turn.canSuggest(true, true));
            assertThrows(IllegalStateException.class, () -> turn.feed(null, null));
            turn.reset();
            assertFalse(turn.hasSpeech());
            assertEquals(0, turn.revision());
        }
    }

    @Test public void softReversalBeforeTimeoutInvalidatesThePendingAction() {
        for (int wait : new int[]{1400, 1700, 1950, 2700}) {
            var turn = new VietnameseSpeech(wait);
            int pause = VietnameseSpeech.RATE * wait / 1000;
            short[] quiet = new short[pause];
            short[] speech = new short[4800];
            Arrays.fill(speech, (short) 820);
            turn.append(quiet, 3200);
            turn.append(speech, speech.length);
            int tentative = turn.revision();
            turn.append(quiet, pause - 160);
            assertTrue(turn.canDecode());
            assertFalse(turn.ended());

            // A quieter second word is present in the audio. It never crosses
            // the energy threshold, but the independent detector confirms it.
            short[] correction = new short[160];
            Arrays.fill(correction, (short) 48);
            turn.append(correction, correction.length);
            int actual = tentative + pause;
            turn.extendVoice(actual);
            assertEquals(actual, turn.revision());
            assertFalse(turn.canDecode());
            assertFalse(turn.canSuggest(true, true));
            turn.extendVoice(tentative);
            turn.extendVoice(actual + pause);
            assertEquals(actual, turn.revision());
            turn.append(quiet, pause - 1);
            assertFalse(turn.ended());
            turn.append(quiet, 1);
            assertTrue(turn.ended());
            assertEquals(48, turn.checkAudio()[actual - 1]);

            turn.reset();
            turn.append(quiet, pause);
            turn.extendVoice(pause);
            assertEquals(0, turn.revision());
            assertFalse(turn.hasSpeech());
            assertFalse(turn.ended());
        }
    }

    @Test public void expirationAndCorrectionsNeverReviveAnEarlierConfirmation() {
        var gate = new CommandSession.Confirmation();
        var executed = new ArrayList<String>();
        for (String approval : List.of("xác nhận", "đồng ý", "đúng rồi", "thực hiện", "yes", "confirm")) {
            for (long invalidTime : new long[]{949, 45_950, 45_951, Long.MAX_VALUE}) {
                gate.request("mở YouTube", 950, executed::add);
                assertFalse(approval, gate.consume(approval, invalidTime));
                assertFalse(approval, gate.consume(approval, 951));
            }
            gate.request("mở YouTube", 1000, executed::add);
            gate.request("mở Facebook", 1100, executed::add);
            assertTrue(approval, gate.consume(approval, 1101));
            assertFalse(approval, gate.consume(approval, 1102));
            assertEquals(List.of("mở Facebook"), executed);
            executed.clear();
        }
    }

    @Test public void approvalQuestionConsumesTheStepWithoutExecutingIt() {
        var gate = new CommandSession.Confirmation();
        var executed = new ArrayList<String>();
        for (String approval : List.of("xác nhận", "xac nhan", "đồng ý", "dong y", "đúng rồi", "thực hiện",
                "confirm", "yes", "do it")) {
            for (String question : List.of(approval + "?", "Jovi, " + approval + " ?!", "Jovi? " + approval,
                    Normalizer.normalize(approval + "??", Normalizer.Form.NFD))) {
                gate.request("đọc màn hình", 1000, executed::add);
                assertFalse(question, gate.consume(question, 45_999));
                assertFalse(question, gate.pending());
                assertFalse(question, gate.consume(approval, 45_999));
                assertTrue(question, executed.isEmpty());
            }
            gate.request("đọc màn hình", 1000, executed::add);
            assertTrue(approval, gate.consume("Jovi, " + approval + "!", 45_999));
            assertEquals(List.of("đọc màn hình"), executed);
            executed.clear();
        }
    }

    @Test public void communicationDeadlineAppliesToEveryStepIncludingARevisedDestination() {
        var turn = new Communication.Turn();
        var accepted = new ArrayList<String>();
        for (String reply : List.of("gọi đi", "gửi đi", "gui di", "mở bản nháp", "call now", "send it")) {
            for (long t : new long[]{1999, 47_000, 47_001, Long.MAX_VALUE}) {
                turn.start(1000, destination -> turn.start(2000, accepted::add));
                assertTrue(turn.answer(2000, "Hạ"));
                assertTrue(turn.active());
                assertFalse(reply, turn.answer(t, reply));
                assertFalse(reply, turn.active());
                assertFalse(reply, turn.answer(2001, reply));
                assertTrue(accepted.isEmpty());
            }
            turn.start(2000, accepted::add);
            assertTrue(reply, turn.answer(46_999, reply));
            assertFalse(reply, turn.answer(46_999, reply));
            assertEquals(List.of(reply), accepted);
            accepted.clear();
        }
    }

    @Test public void transcriptQuestionsRemainIntactWhenDictatedAsMessageContent() {
        var turn = new Communication.Turn();
        var collected = new ArrayList<String>();
        for (String body : List.of("Mai bạn đi không?", "Bạn đến chưa?", "Are you here?")) {
            turn.start(100, collected::add);
            assertTrue(body, turn.answer(101, body));
            assertEquals(body, collected.get(collected.size() - 1));
            assertEquals(body, MessageDraft.parse("Nhắn cho Mai là " + body).body());
        }
    }

    @Test public void questioningAReviewedDestinationDoesNotAuthorizeCommunication() {
        var turn = new Communication.Turn();
        var authorized = new ArrayList<String>();
        for (var approval : List.of("gửi đi", "gọi đi", "gui di", "send it", "send sms", "gửi sms",
                "call now", "mở bản nháp", "open draft")) {
            for (var end : List.of("?", " ?!", "??", "？", "!")) {
                String raw = Normalizer.normalize("Jovi, " + approval + end, Normalizer.Form.NFD);
                turn.start(2000, answer -> {
                    String word = Communication.approval(answer);
                    if (Communication.confirmsAnswer(false, answer) || Communication.confirmsAnswer(true, answer)
                            || Communication.confirmsSms(word)
                            || MessageDraft.confirmsDraft(word)) authorized.add(approval);
                });
                turn.answer(46_999, raw);
                assertFalse(approval, turn.active());
                assertFalse(approval, turn.answer(46_999, approval));
                if (end.equals("!")) assertEquals(raw, List.of(approval), authorized);
                else assertTrue(raw, authorized.isEmpty());
                authorized.clear();
            }
        }
    }

    private static void expectReview(String first, String other) {
        String description = first + " vs " + other;
        assertTrue(description, SpeechCommandPolicy.reviewDisagreement(first, other));
        assertNull(description, VoiceInput.firstPhrase(List.of(first, other), new float[]{.96f, .94f}));
    }
}


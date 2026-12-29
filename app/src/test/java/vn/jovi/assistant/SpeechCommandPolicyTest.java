package vn.jovi.assistant;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class SpeechCommandPolicyTest {
    @Test public void fiveNaturalVietnameseCommandsRetainWeakFillers() {
        for (String phrase : List.of("mở giúp mình youtube", "bật đèn pin lên", "hẹn giờ hai phút",
                "thời tiết hôm nay", "pin còn bao nhiêu")) {
            assertTrue(phrase, SpeechCommandPolicy.reliable(phrase, new double[]{.91, .12, .83, .92}));
        }
    }

    @Test public void requireEvidenceForTheWholePhraseAndFirstWord() {
        assertFalse(SpeechCommandPolicy.reliable("mở youtube", new double[]{.04, .99}));
        assertFalse(SpeechCommandPolicy.reliable("bật đèn pin", new double[]{.51, .23, .19}));
        assertFalse(SpeechCommandPolicy.reliable("bật [unk]", new double[]{1, 1}));
        assertFalse(SpeechCommandPolicy.reliable("gọi", new double[]{Double.NaN}));
        assertFalse(SpeechCommandPolicy.reliable("gọi", new double[]{1.2}));
        assertFalse(SpeechCommandPolicy.reliable("", new double[]{1}));
        assertTrue(SpeechCommandPolicy.reliable("hủy", new double[]{.01}));
    }

    @Test public void closeConflictingAndroidResultsFailClosed() {
        assertTrue(conflict("gọi mẹ", "đừng gọi mẹ", .82f, .78f));
        assertTrue(conflict("bật đèn pin", "tắt đèn pin", .84f, .81f));
        assertTrue(conflict("Turn on Bluetooth", "Do not turn on Bluetooth", .61f, .65f));
        assertFalse(conflict("đừng gọi mẹ", "gọi mẹ", .8f, .9f));
        assertFalse(conflict("hủy", "gọi mẹ", .01f, .99f));
        assertFalse(conflict("bật đèn pin", "tắt đèn pin", .91f, .37f));
        assertFalse(conflict("bật đèn pin", "bật đèn pin!", .75f, .74f));
        assertFalse(conflict("mở bản đồ", "mở bản đồ", -1, -1));
    }

    @Test public void strongLocalHypothesesAreReviewOnlyAndRequireEvidence() {
        assertTrue(review("mộ dung yên đồng hồ", "mở giúp mình đồng hồ"));
        assertTrue(review("điểm còn bao nhiêu", "pin còn bao nhiêu"));
        assertTrue(review("mở", "mở youtube"));
        assertFalse(review("đừng mở", "mở youtube"));
        assertFalse(review("không bật đèn pin", "bật đèn pin"));
        assertFalse(review("thôi mở máy ảnh", "mở máy ảnh"));
        assertFalse(review("đừng bật đèn pin", "bật đèn pin"));
        assertFalse(review("gọi mẹ", "mở máy ảnh"));
        assertFalse(review("hủy", "mở đồng hồ"));
        assertFalse(review("mở lịch", "mở youtube"));
        assertFalse(review("bật đèn pin", "tắt đèn pin"));
        assertFalse(review("hẹn giờ ba phút", "hẹn giờ hai phút"));
        assertFalse(review("đi chơi", "hẹn giờ hai phút"));
        assertFalse(review("pin còn bao nhiêu", "pin còn bao nhiêu"));
        assertFalse(review("bệnh viêm", "nhắn cho Lan"));
        assertFalse(SpeechCommandPolicy.shouldReview("mở", new double[]{.5}, "mở youtube", new double[]{1,.2}));
    }

    private boolean review(String original, String candidate) {
        var words = new double[candidate.split(" ").length];
        java.util.Arrays.fill(words, .96);
        return SpeechCommandPolicy.shouldReview(original, new double[]{.85}, candidate, words);
    }

    private boolean conflict(String first, String second, float a, float b) {
        return SpeechCommandPolicy.conflictingAlternative(List.of(first, second), new float[]{a, b}, 0);
    }
    @org.junit.Test public void inconsistentActions() {
        assertTrue(SpeechCommandPolicy.reviewDisagreement("bật đèn pin", "tắt đèn pin"));
        assertTrue(SpeechCommandPolicy.reviewDisagreement("mở máy ảnh", "đừng mở máy ảnh"));
        assertTrue(SpeechCommandPolicy.reviewDisagreement("gọi cho mẹ", "gọi cho anh"));
        assertFalse(SpeechCommandPolicy.reviewDisagreement("bây giờ là mấy giờ", "bây giờ là biết sợ"));
        assertFalse(SpeechCommandPolicy.reviewDisagreement("hôm nay là thứ mấy", "hôm nay là thứ mấy"));
    }

    @Test public void fastRepliesOnlyForCompleteLocalQuestions() {
        for (String text : List.of("bây giờ là mấy giờ", "bạn tên là gì", "hôm nay là thứ mấy",
                "cho mình hỏi hôm nay là ngày bao nhiêu", "điện thoại còn bao nhiêu phần trăm pin",
                "điện thoại còn bao nhiêu phần trăm tin", "pin còn bao nhiêu")) {
            assertTrue(text, SpeechCommandPolicy.localQuestion(text));
        }
        for (String text : List.of("mở đồng hồ", "bật đèn pin", "đặt báo thức mấy giờ",
                "gọi mẹ", "nhắn bạn tên là gì", "đừng hỏi hôm nay là thứ mấy", "hủy",
                "mấy giờ rồi tắt đèn pin", "xác nhận", "pin", "", "gửi pin còn bao nhiêu")) {
            assertFalse(text, SpeechCommandPolicy.localQuestion(text));
        }
        assertFalse(SpeechCommandPolicy.localQuestion(null));
    }

    @Test public void batteryHomophoneIsConfinedToStandaloneQuestions() {
        for (String phrase : List.of("tin còn bao nhiêu", "tin còn bao nhiêu phần trăm",
                "cho mình hỏi tin còn bao nhiêu rồi", "máy của tôi còn mấy phần trăm tin",
                "kiểm tra tin điện thoại còn bao nhiêu phần trăm")) {
            String repaired = SpeechCommandPolicy.normalizeDevicePhrase(phrase);
            assertEquals(phrase, phrase.replace("tin", "pin"), repaired);
            assertEquals(phrase, "pin còn bao nhiêu", NaturalPhrases.rewrite(repaired));
            assertTrue(phrase, SpeechCommandPolicy.localQuestion(phrase));
        }
        for (String phrase : List.of("tin", "gửi tin còn bao nhiêu", "nhắn mẹ tin còn bao nhiêu",
                "tin còn bao nhiêu chưa đọc", "tin nhắn còn bao nhiêu", "mở tin còn bao nhiêu",
                "đừng hỏi tin còn bao nhiêu", "tin còn bao nhiêu rồi gọi Nam", "xác nhận tin còn bao nhiêu")) {
            assertEquals(phrase, phrase, SpeechCommandPolicy.normalizeDevicePhrase(phrase));
            assertFalse(phrase, SpeechCommandPolicy.localQuestion(phrase));
        }
    }

    @Test public void naturalLocalQuestionsShareTheRouterWithoutPromotingActions() {
        for (String phrase : List.of("bây giờ là mấy giờ vậy", "cho tui hỏi bữa nay thứ mấy",
                "giờ ni mấy giờ", "âm lượng hiện tại bao nhiêu", "bạn làm được những gì",
                "pin của mình còn nhiêu phần trăm", "cậu tên gì")) {
            assertTrue(phrase, SpeechCommandPolicy.localQuestion(phrase));
        }
        for (String phrase : List.of("đừng cho tui hỏi bữa nay thứ mấy", "xem giờ rồi mở nhạc",
                "xác nhận", "nhắn mẹ bây giờ là mấy giờ", "mở máy tính", "tắt đèn",
                "pin còn bao nhiêu nhưng thôi", "tăng âm lượng lên một chút")) {
            assertFalse(phrase, SpeechCommandPolicy.localQuestion(phrase));
        }
    }

    @Test public void askBeforeActingWhenAnAlternativeCancelsOrChangesARequest() {
        for (String alternate : List.of("bật đèn pin à thôi", "bạn ơi đừng bật đèn pin",
                "làm ơn tắt đèn pin", "khoan bật đèn pin")) {
            assertTrue(alternate, SpeechCommandPolicy.reviewDisagreement("bật đèn pin", alternate));
            assertTrue(alternate, conflict("bật đèn pin", alternate, .90f, .88f));
        }
        assertTrue(SpeechCommandPolicy.reviewDisagreement("hẹn giờ hai phút", "hẹn giờ hai giờ"));
        assertTrue(conflict("đặt báo thức sáu giờ", "đặt báo thức bảy giờ", .9f, .89f));
        assertFalse(SpeechCommandPolicy.reviewDisagreement("hẹn giờ hai phút", "hẹn giờ 120 giây"));
        assertFalse(SpeechCommandPolicy.reviewDisagreement("thời tiết hôm nay", "thời tiết hôm nay thế nào"));
        assertFalse(SpeechCommandPolicy.reviewDisagreement("mở máy tính", "mở ứng dụng máy tính"));
        assertFalse(SpeechCommandPolicy.reviewDisagreement("mở giúp mình ứng dụng máy tính", "mộ dung hi nhiên rất máy tính"));
        assertTrue(SpeechCommandPolicy.reviewDisagreement("mở máy tính", "lam on dung mo may tinh"));
    }
}

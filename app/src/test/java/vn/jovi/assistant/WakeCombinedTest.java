package vn.jovi.assistant;

import org.junit.Test;

import java.text.Normalizer;
import java.util.List;

import static org.junit.Assert.*;

public final class WakeCombinedTest {
    @Test public void requestsOnlyProposeKnownPackages() {
        for (String text : List.of("mở Zalo", "mở za lô", "vào ứng dụng Zalo",
                "Mở giúp mình Zalo với!", "Làm ơn mở ứng dụng gia lô cho tôi nhé",
                "vui lòng mở app zalo lên", "mở Zalo giùm tui")) {
            assertEquals(text, "com.zing.zalo", WakeLaunch.target(text));
            assertEquals(text, "com.zing.zalo", WakeLaunch.target(
                    Normalizer.normalize(text, Normalizer.Form.NFD)));
            assertFalse(text, WakeQuery.allowed(text));
        }
        assertEquals("com.google.android.youtube", WakeLaunch.target("mở Youtube"));
        assertEquals("com.facebook.orca", WakeLaunch.target("mở Messenger"));
    }

    @Test public void noImplicitOrCompoundActionFromBufferedSpeech() {
        assertNull(WakeLaunch.target(null));
        for (String text : List.of("", "đồng ý", "xác nhận", "Jovi ơi mở Zalo", "mở", "Zalo",
                "đừng mở Zalo", "mở Zalo rồi gọi An", "mở zalo hoặc facebook", "mở zalo và youtube",
                "mở Zalo nhắn tin", "mở Zalo hủy", "mở Zalo không", "mở ZaloPay", "mở Zalo Pay",
                "mở ứng dụng Ngân hàng", "mở Zalo Lite", "mở com.zing.zalo", "mở Zalo\nđồng ý",
                "mở Zalo gửi mã OTP", "mở Zalo, xác nhận", "mở Zalo 1234", "mở za\u200blo",
                "mở Zalo. Đừng mở", "mở Zalo tìm kiếm", "đóng Zalo", "mở Zalo Facebook",
                "tắt máy", "mở trợ lý", "mộ zalo", "mở đồng ý", "mở MoMo")) {
            assertNull(text, WakeLaunch.target(text));
            assertFalse(text, WakeQuery.allowed(text));
        }
    }

    @Test public void shortNaturalQuestionsRemainLocal() {
        for (String text : List.of("Thứ mấy rồi?", "Bữa nay thứ mấy vậy", "Ngày bao nhiêu",
                "Mấy giờ rồi nhỉ?", "Cho tui hỏi bây giờ là mấy giờ",
                "Pin còn mấy phần trăm", "máy còn bao nhiêu phần trăm pin",
                "Hôm ni là ngày mấy", "Coi giùm mình pin còn bao nhiêu với")) {
            assertTrue(text, WakeQuery.allowed(text));
            assertNull(text, WakeLaunch.target(text));
            assertNotNull(text, new CommandSession().resolvePanelTopic(text, 1));
        }
        for (String text : List.of("tin còn bao nhiêu", "mấy giờ rồi gửi tin",
                "hỏi mã pin", "đừng nói ngày mấy", "hủy", "pin", "bạn tên gì",
                "pin còn bao nhiêu\nmở Zalo", "mấy giờ, rồi gọi mẹ", "âm lượng bao nhiêu")) {
            assertFalse(text, WakeQuery.allowed(text));
        }
    }

    private static WakeAlias.Word[] words(String text) {
        String[] tokens = text.split(" ");
        var data = new WakeAlias.Word[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            data[i] = new WakeAlias.Word(tokens[i], i * .25, (i + 1) * .25, .99);
        }
        return data;
    }

    @Test public void independentVerificationMustAgreeOnTheEndOfTheName() {
        assertTrue(WakeAlias.aligned(.92, .97));
        assertFalse(WakeAlias.aligned(.92, 1.06));
        assertFalse(WakeAlias.aligned(.92, -1));
        assertFalse(WakeAlias.aligned(-1, -1));
        assertFalse(WakeAlias.aligned(.92, Double.NaN));
        assertFalse(WakeAlias.aligned(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY));
    }

    @Test public void verificationIsLimitedToOptedInCompleteClipsAndErasesOnReset() {
        var buffer = new short[1600];
        java.util.Arrays.fill(buffer, (short) 440);
        for (boolean optedIn : new boolean[]{true, false}) {
            var audio = new WakeAudio(optedIn);
            for (int i=0; i<15; i++) audio.append(buffer, buffer.length);
            assertNull(audio.verificationBuffer());
            for (int i=0; i<11; i++) audio.append(new short[1600], 1600);
            short[] borrowed = audio.verificationBuffer();
            if (optedIn) {
                assertNotNull(borrowed);
                assertTrue(audio.verificationSamples() <= borrowed.length);
                assertTrue(borrowed[6000] > 0);
            } else assertNull(borrowed);
            audio.reset();
            if (borrowed != null) for (short sample : borrowed) assertEquals(0, sample);
            assertNull(audio.verificationBuffer());
        }
    }

    @Test public void shortQuestionMayHaveOnlyOneLateTokenInWakeVocabulary() {
        var alias = new WakeAlias("", VoicePack.VI);
        String phrase = "chô vi ơi vi";
        var data = words(phrase);
        data[3] = new WakeAlias.Word("vi", 1.53, 1.92, .64);
        assertEquals(.75, alias.validatedBoundary(phrase, data, true), 0);
        assertEquals(-1, alias.validatedBoundary(phrase, data, false), 0);
        data[3] = new WakeAlias.Word("vi", 1.75, 2.01, .99);
        assertEquals(-1, alias.validatedBoundary(phrase, data, true), 0);
    }

    @Test public void ambiguousDateSuffixIsNeverItselfAWake() {
        var alias = new WakeAlias("", VoicePack.VI);
        String phrase = "chô vi ơi khi chô vi";
        var data = words(phrase);
        assertEquals(-1, alias.validatedBoundary(phrase, data, true), 0);
        data[3] = new WakeAlias.Word("khi", .75, 1.0, .61);
        assertEquals(.75, alias.validatedBoundary(phrase, data, true), 0);
        assertEquals(-1, alias.validatedBoundary(phrase, data, false), 0);
        data[0] = new WakeAlias.Word("chô", 0, .25, .81);
        assertEquals(-1, alias.validatedBoundary(phrase, data, true), 0);
    }
}

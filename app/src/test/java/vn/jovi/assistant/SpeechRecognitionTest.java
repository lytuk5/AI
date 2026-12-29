package vn.jovi.assistant;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.Test;

import static org.junit.Assert.*;

public final class SpeechRecognitionTest {
    @Test public void localRepairPreservesRegionalPronounsAndCourtesy() {
        for (String subject : List.of("tôi", "mình", "tui", "tớ", "anh", "chị", "em")) {
            for (String verb : List.of("bật", "tắt")) {
                for (String noun : List.of("đèn", "đèn tin", "đèn pi", "đèn pin")) {
                    String tail = " giùm " + subject + " với nha";
                    String fixed = SpeechCommandPolicy.normalizeDevicePhrase(verb + " " + noun + tail);
                    assertEquals(verb + " đèn pin" + tail, fixed);
                    assertEquals(verb + " đèn pin", NaturalPhrases.rewrite(fixed));
                    assertEquals(fixed, SpeechCommandPolicy.normalizeDevicePhrase(fixed));
                }
            }
        }
    }

    @Test public void decomposedVietnameseDiacriticsRetainTheirMeaning() {
        String words = Normalizer.normalize("tắt đèn tin giùm tui", Normalizer.Form.NFD);
        assertEquals("tắt đèn pin giùm tui", SpeechCommandPolicy.normalizeDevicePhrase(words));
        String draft = Normalizer.normalize("nhắn cho Hạ là tắt đèn đi", Normalizer.Form.NFD);
        assertEquals(draft, SpeechCommandPolicy.normalizeDevicePhrase(draft));
        assertFalse(SpeechCommandPolicy.reviewDisagreement(draft, Normalizer.normalize(draft, Normalizer.Form.NFC)));
    }

    @Test public void doNotSuggestAnActionOverAnAccentOrRegionalStopCue() {
        for (String prefix : List.of("hổng", "hông", "khỏi", "ngưng", "khoan", "thôi")) {
            assertFalse(prefix, SpeechCommandPolicy.shouldReview(prefix + " bật đèn", new double[]{.3,.9,.9},
                    "bật đèn pin", new double[]{.95,.95,.95}));
        }
    }

    @Test public void noRepairInsideMessagesQuestionsNegationsOrMultipleActions() {
        for (String text : List.of("đừng bật đèn tin", "hổng bật đèn tin giúp mình", "tắt đèn tin à",
                "bật đèn tin giúp em được không", "bật đèn giùm tui rồi tắt", "bật đèn trong phòng",
                "nhắn cho anh là tắt đèn đi", "gửi tin điện thoại còn bao nhiêu phần trăm",
                "mở tin nhắn", "xác nhận bật đèn tin", "đổi tên thành tin", "bật đèn tin?")) {
            assertEquals(text, SpeechCommandPolicy.normalizeDevicePhrase(text));
        }
    }

    @Test public void ambiguousLevelsDestinationsAndRegionalStopsNeedReview() {
        String[][] pairs = {
                {"chỉnh âm lượng 30 phần trăm", "chỉnh âm lượng 80 phần trăm"},
                {"chỉnh độ sáng màn hình hai mươi phần trăm", "chỉnh độ sáng màn hình chín mươi phần trăm"},
                {"tăng âm lượng", "tăng độ sáng"},
                {"làm màn hình tối hơn", "làm màn hình sáng hơn"},
                {"bật đèn pin giùm tui", "bạn ơi tắt đèn pin giúp em nha"},
                {"chỉ đường đến Huế", "chỉ đường đến Hà Nội"},
                {"bật đèn pin", "khỏi bật đèn pin"},
                {"bật đèn pin", "bật đèn pin à ngưng"},
                {"mở đồng hồ", "hổng mở đồng hồ"},
                {"gọi Hà", "gọi Hạ"},
                {"mở giúp mình ứng dụng máy tính", "mở đồng hồ"},
                {"mở YouTube", "mở TikTok"},
                {"hẹn giờ ba phút", "chỉnh âm lượng ba phần trăm"},
                {"đặt báo thức lúc bảy giờ", "đặt báo thức lúc bây giờ"},
                {"đặt báo thức lúc sáu giờ sáng mai", "đặt báo thức lúc sáu giờ sáng nay"},
                {"đặt báo thức lúc sáu giờ sáng nay", "đặt báo thức lúc sáu giờ sáng mai"},
                {"nhờ đánh thức mình lúc sáu giờ sáng mai", "đặt báo thức lúc sáu giờ sáng hôm nay"}
        };
        for (var pair : pairs) {
            String message = Arrays.toString(pair);
            assertTrue(message, SpeechCommandPolicy.reviewDisagreement(pair[0], pair[1]));
            assertTrue(message, SpeechCommandPolicy.conflictingAlternative(
                    Arrays.asList(pair), new float[]{.88f,.85f}, 0));
        }
    }

    @Test public void equivalentSettingsAndCourtesyDoNotCreateAConflict() {
        String[][] pairs = {
                {"âm lượng 30%", "âm lượng ba mươi phần trăm"},
                {"độ sáng màn hình 40 phần trăm", "chỉnh độ sáng bốn mươi"},
                {"bật đèn pin giúp tui với", "bật đèn tin giúp mình"},
                {"làm màn hình tối hơn", "giảm độ sáng"},
                {"tăng âm lượng", "tăng âm lượng lên một chút"},
                {"gọi Hà", "  Gọi Hà!"},
                {"mở giúp mình ứng dụng máy tính", "mở máy tính"},
                {"mở YouTube", "mở iu túp"},
                {"mở Zalo", "mở gia lô"},
                {"đặt báo thức lúc bảy giờ", "đặt báo thức 7h"}
        };
        for (var pair : pairs) {
            assertFalse(Arrays.toString(pair), SpeechCommandPolicy.reviewDisagreement(pair[0], pair[1]));
            assertFalse(Arrays.toString(pair), SpeechCommandPolicy.conflictingAlternative(
                    Arrays.asList(pair), new float[]{.88f,.85f}, 0));
        }
    }

    private static void add(VietnameseSpeech speech, int ms, int amplitude) {
        short[] samples = new short[ms * 16];
        Arrays.fill(samples, (short) amplitude);
        speech.append(samples, samples.length);
    }

    @Test public void fanCalibrationToleratesOneStartupDropoutAndOneClick() {
        for (int rms : new int[]{114,155,260,330}) {
            var turn = new VietnameseSpeech();
            var random = new Random(rms);
            short[] fan = new short[16000 * 2];
            int peak = (int) Math.round(rms * Math.sqrt(3));
            for (int i = 0; i < fan.length; i++) fan[i] = (short)(random.nextInt(2 * peak + 1) - peak);
            add(turn, 10, 0);
            add(turn, 10, 2000);
            turn.append(fan, fan.length);
            assertFalse("ambient " + rms, turn.hasSpeech());
            add(turn, 240, 950);
            turn.append(fan, fan.length);
            assertTrue("endpoint " + rms, turn.ended());
        }
    }

    @Test public void lateSoftSyllableAfterDigitalSilenceInvalidatesTheDraft() {
        var turn = new VietnameseSpeech();
        add(turn, 200, 0);
        add(turn, 230, 90);
        assertFalse(turn.hasSpeech());
        add(turn, 210, 900);
        add(turn, 1600, 0);
        assertTrue(turn.canDecode());
        int first = turn.revision();
        add(turn, 90, 90);
        assertTrue(turn.revision() > first);
        assertFalse(turn.canDecode());
        add(turn, 1690, 0);
        assertFalse(turn.ended());
        add(turn, 10, 0);
        assertTrue(turn.ended());
        turn.reset();
        add(turn, 210, 90);
        assertFalse(turn.hasSpeech());
    }

    @Test public void immediateShortSpeechAndItsLeadingSoundsAreRetained() {
        var turn = new VietnameseSpeech();
        for (int i = 0; i < 24; i++) add(turn, 10, i % 2 == 0 ? 170 : 370);
        add(turn, 1700, 0);
        assertTrue(turn.ended());
        assertEquals(170 / 32768f, turn.waveform()[0], 0f);
        assertEquals(170, turn.checkAudio()[0]);
    }
}

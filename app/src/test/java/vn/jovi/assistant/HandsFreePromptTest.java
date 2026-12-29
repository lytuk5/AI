package vn.jovi.assistant;

import org.junit.Test;
import java.text.Normalizer;
import static org.junit.Assert.*;

public class HandsFreePromptTest {
    @Test public void acceptsLocalQuestionsOnly() {
        for (String text : new String[]{"Bây giờ là mấy giờ?", "Hôm nay thứ mấy",
                "Cho mình hỏi pin còn bao nhiêu phần trăm", "Hôm nay ngày mấy",
                "Hôm nay là ngày bao nhiêu", "Điện thoại còn bao nhiêu pin"}) {
            assertTrue(text, WakeQuery.allowed(text));
            assertTrue(text, WakeQuery.allowed(Normalizer.normalize(text, Normalizer.Form.NFD)));
        }
    }

    @Test public void combinedClipCannotAuthorizeAnyAction() {
        for (String text : new String[]{null, "", "đồng ý", "gửi đi", "chấp nhận", "tắt máy",
                "pin còn bao nhiêu rồi bật đèn", "đừng hỏi hôm nay thứ mấy",
                "cho mình hỏi bây giờ là mấy giờ, rồi gọi mẹ", "đọc thông báo",
                "tin còn bao nhiêu", "gửi tin nhắn mấy giờ", "trả lời", "mở pin", "mấy giờ\nđóng"}) {
            assertFalse(text, WakeQuery.allowed(text));
        }
    }

    @Test public void rejectUnknownPauseValuesAndPreserveDefault() {
        assertEquals(0,CommandPause.index(1400));
        assertEquals(1,CommandPause.index(1700));
        assertEquals(2,CommandPause.index(1950));
        assertEquals(3,CommandPause.index(2700));
        assertEquals(1,CommandPause.index(50));
        assertEquals(1,CommandPause.index(Integer.MAX_VALUE));
    }

    @Test public void waitForTheSelectedGapAfterTheFinalWord() {
        for (int pause : new int[]{1400,1700,1950,2700}) {
            VietnameseSpeech speech = new VietnameseSpeech(pause);
            short[] voiced = new short[4000];
            java.util.Arrays.fill(voiced,(short)600);
            short[] gap = new short[pause * 16];
            for(int i=0;i<2;i++) {
                speech.append(voiced,voiced.length);
                speech.append(gap,gap.length-160);
                assertTrue(speech.hasSpeech());
                assertFalse(speech.ended());
            }
            speech.append(gap,160);
            assertTrue(speech.ended());
        }
    }

    @Test public void digitalSilenceDoesNotObscureLaterQuietSpeech() {
        InputContinuity stream=new InputContinuity();
        short[] data = new short[16000];
        data[15999] = 2;
        stream.observe(data,15999);
        assertFalse(stream.emptyStream());
        stream.observe(data,16000);
        stream.observe(data,1);
        assertTrue(stream.emptyStream());
        data[0] = -6;
        stream.observe(data,16000);
        assertFalse(stream.emptyStream());
        data[0] = 0;
        stream.observe(data,16000);
        stream.observe(data,16000);
        assertFalse(stream.emptyStream());
    }
}

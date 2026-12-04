package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class GeminiQuestionTest {
    @Test public void recognizesSpokenQuestionsWithoutQuestionMarks() {
        for (String phrase : new String[]{
                "Jovi, tại sao bầu trời có màu xanh", "Thủ đô Việt Nam là gì",
                "Hôm nay trời có mưa không", "What is the capital of Vietnam"
        }) {
            assertTrue(phrase, GeminiQuestion.isQuestion(phrase));
        }
    }

    @Test public void keepsImperativeCommandsAndEmptyTextOutOfGemini() {
        for (String phrase : new String[]{
                "Mở YouTube?", "Bấm Tìm kiếm", "Gửi đi?", "Reply with?", "Jovi", "?"
        }) {
            assertFalse(phrase, GeminiQuestion.isQuestion(phrase));
        }
    }
}

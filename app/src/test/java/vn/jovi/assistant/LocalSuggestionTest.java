package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class LocalSuggestionTest {
    @Test public void tolerateMinorTypos() {
        assertEquals("Pin còn bao nhiêu?", LocalSuggestion.match("pin còn bao nhieu phàn trăm vậy", true));
        assertEquals("What time is it?", LocalSuggestion.match("what tiem is it", false));
        assertTrue(YouTubeSearch.recognizes(LocalSuggestion.match("Nhạc giúp tập trung học bàii", true)));
    }

    @Test public void skipSensitiveOrUnsupportedPhrases() {
        for (String phrase : new String[]{"", "tự lái xe", "đừng kiểm tra âm lượng loa",
                "gọi Mai", "tin nhắn về pin còn bao nhiêu", "mật khẩu máy con bao nhiêu pin",
                "what time is it 123456", "ngày", "thời tiết Đà Nẵng"}) {
            assertNull(phrase, LocalSuggestion.match(phrase, true));
        }
    }
}

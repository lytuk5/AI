package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class NaturalPhrasesTest {
    @Test public void indirectLightRequestsStillUseTheExistingTorchCommand() {
        for (String request : new String[]{"Tối quá, mở đèn giúp mình.", "Cho mình chút ánh sáng đi.",
                "Tối quá bật cái đèn pin lên cho tôi với", "Jovi ơi, cho tui một xíu ánh sáng nhé!"}) {
            assertEquals(request, "bật đèn pin", NaturalPhrases.rewrite(request));
        }
        for (String other : new String[]{"Tối quá", "Đừng bật đèn pin", "Tối quá đừng mở đèn giúp mình",
                "Nhắn An là cho mình chút ánh sáng đi", "Cho mình chút ánh sáng đi rồi gọi An",
                "Tìm bài hát cho mình chút ánh sáng đi", "Tối quá, mở đèn phòng ngủ giúp mình",
                "Ánh sáng là gì?", "Không cho mình chút ánh sáng đi", "Cho mình chút ánh sáng xanh"}) {
            assertNotEquals(other, "bật đèn pin", NaturalPhrases.rewrite(other));
        }
    }

    @Test public void musicAlwaysUsesAnExplicitSearchWithNoAutomaticSelection() {
        String[][] cases = {
                {"Tao muốn nghe nhạc chill.", "nhạc chill"},
                {"Kiếm bài gì nghe thư giãn đi.", "nhạc thư giãn"},
                {"Mở YouTube bật nhạc nhẹ cho tao.", "nhạc nhẹ"},
                {"Jovi Jovi, mở YouTube, rồi mở nhạc để tập trung làm việc nhé!", "nhạc tập trung làm việc"},
                {"Jovi ơi, cho mình nghe một chút nhạc không lời với.", "nhạc không lời"},
                {"tim giup tui nhac lo-fi tren YouTube di", "nhạc lofi"},
                {"Bật nhạc để học bài", "nhạc học bài"},
                {"Tìm nhạc gì nghe thư giãn", "nhạc thư giãn"},
                {"mở nhạc trên YouTube", "nhạc"},
                {"Please play some relaxing music on YouTube", "nhạc thư giãn"},
                {"Find me some focus music please", "nhạc tập trung làm việc"}
        };
        for (String[] example : cases) {
            String result = NaturalPhrases.rewrite(example[0]);
            assertEquals(example[0], "tìm video " + example[1] + " trên YouTube", result);
            assertTrue(YouTubeSearch.recognizes(result));
            assertFalse(YouTubeSearch.needsQuery(result));
            assertFalse(YouTubeSearch.unsafe(result));
            assertNull(YouTubeSearch.searchAndPlay(result));
            assertFalse(CommandSession.simpleLaunch(result));
            assertEquals(result, NaturalPhrases.rewrite(result));
        }
    }

    @Test public void colloquialReadOnlyRequestsRouteToExistingLocalHandlers() {
        assertTrue(DeviceInput.isBattery(NaturalPhrases.rewrite("Jovi ơi, pin máy giờ còn bao nhiêu rồi?")));
        assertTrue(DeviceInput.isBattery(NaturalPhrases.rewrite("Điện thoại của tui còn mấy phần trăm pin vậy?")));
        assertEquals(DeviceInput.Kind.VOLUME_READ,
                DeviceInput.parse(NaturalPhrases.rewrite("Âm lượng hiện tại đang ở mức bao nhiêu phần trăm?")).kind());
        assertEquals(QuestionRoute.TIME, QuestionRoute.classify(NaturalPhrases.rewrite("Mấy giờ vậy?")));
        assertEquals(QuestionRoute.DATE, QuestionRoute.classify(NaturalPhrases.rewrite("Nay là thứ mấy?")));
        assertEquals(QuestionRoute.HELP, QuestionRoute.classify(NaturalPhrases.rewrite("Có những lệnh nào?")));
    }

    @Test public void neverTransformDictationNegationOrUnrecognizedArguments() {
        for (String phrase : new String[]{null, "", "  giữ nguyên.  ", "Tôi không muốn nghe nhạc chill",
                "đừng mở nhạc", "đừng bật nhạc chill", "Nhắn cho An là mở nhạc nhẹ",
                "Mở YouTube bật nhạc rồi gọi Mai", "Nhập bật nhạc", "Mở nhạc cho An",
                "Tìm nhạc chill OTP 123456", "Bật nhạc cho tôi rồi đọc thông báo",
                "Bật nhạc trên Spotify", "Bật nhạc chill trong 5 phút", "Why play music?",
                "tìm video học Python trên YouTube rồi phát video thứ hai", "tăng âm lượng lên 60%",
                "đọc mã PIN của tôi", "Đặt nhắc tôi đi học", "mở nhạc" + " ".repeat(500)}) {
            assertSame(phrase, phrase, NaturalPhrases.rewrite(phrase));
        }
    }
}

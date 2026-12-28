package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;
import static vn.jovi.assistant.DeviceInput.Kind.*;

public class EverydayLanguageTest {
    private static String normalize(String phrase) {
        return NaturalPhrases.rewrite(CommandSession.request(phrase));
    }

    @Test public void keepsDestinationsAndDropsPoliteRequests() {
        String[][] routes = {
            {"mo google maps tim duong di toi Dai hoc Nguyen Tat Thanh co so Quan 4 nhe", "dai hoc nguyen tat thanh co so quan 4"},
            {"Mở Google Maps tìm đường đi tới Đại học Nguyễn Tất Thành cơ sở Quận 4 nhé", "đại học nguyễn tất thành cơ sở quận 4"},
            {"Jovi ơi, bạn có thể chỉ đường đến Đại học Nguyễn Tất Thành giúp mình được không?", "đại học nguyễn tất thành"},
            {"Mở Google Maps tìm đường đi tới Đại học Nguyễn Tất Thành cơ sở quận 4 nhé!", "đại học nguyễn tất thành cơ sở quận 4"},
            {"Dẫn mình đến Chợ Bến Thành với", "chợ bến thành"},
            {"Tìm giúp tôi đường đến 300A Nguyễn Tất Thành, Quận 4 trên Google Maps", "300a nguyễn tất thành, quận 4"},
            {"Chỉ đường đến Bản Voi", "bản voi"},
            {"Chỉ đường đến Học viện Hàng không Việt Nam", "học viện hàng không việt nam"},
            {"Could you show me directions to Ho Chi Minh City on Google Maps please?", "ho chi minh city"},
            {"How do I get to District 3?", "district 3"}
        };
        for (String[] pair : routes) {
            String text = normalize(pair[0]);
            assertFalse(text, CommandSession.simpleLaunch(text));
            assertEquals(text, new DeviceInput(DIRECTIONS, -1, pair[1]), DeviceInput.parse(text));
        }
    }

    @Test public void noDirectionsForDictatedPrivateOrAmbiguousPlace() {
        for (String phrase : new String[]{"Nhắn Nam là dẫn mình đến trường", "Đừng dẫn tôi tới trường",
                "Could you not take me to school?", "Ghi chú chỉ đường đến trường",
                "Bạn có thể đưa mình đến nhà tôi được không?", "Dẫn tôi đến OTP 123456",
                "Mở Google Maps chỉ đường tới trường rồi gọi An", "Take me to my home",
                "Navigate to HCM and call Mai", "Dẫn tôi tới trường, không phải công viên",
                "Chỉ đường đến giúp tôi", "Take me to https://example.org"}) {
            DeviceInput input = DeviceInput.parse(normalize(phrase));
            assertTrue(phrase, input == null || input.kind() == INVALID_DESTINATION);
        }
    }

    @Test public void newMusicQueriesNeverSelectAResult() {
        String[][] cases = {
            {"Bạn có thể bật cho mình nghe nhạc trẻ được không?", "nhạc trẻ"},
            {"Tôi muốn nghe nhạc nhé", "nhạc"},
            {"Tôi muốn nghe nhạc nhẹ nhé", "nhạc nhẹ"},
            {"Cho tui nghe vài bài nhạc Việt đi", "nhạc Việt"},
            {"Jovi ơi, bật giùm tôi nhạc khi tập thể dục", "nhạc tập gym"},
            {"Could you put on some classical music please?", "nhạc cổ điển"},
            {"I’d like to hear some meditation music", "nhạc thiền"},
            {"Can you find me some indie music on YouTube?", "nhạc indie"}
        };
        for (String[] pair : cases) {
            String result = normalize(pair[0]);
            assertEquals(pair[0], "tìm video " + pair[1] + " trên YouTube", result);
            assertTrue(YouTubeSearch.recognizes(result));
            assertFalse(YouTubeSearch.unsafe(result));
            assertNull(YouTubeSearch.searchAndPlay(result));
            assertEquals(result, normalize(result));
        }
    }

    @Test public void noNewActionForNegationDictationOrPrivateArguments() {
        for (String phrase : new String[]{"Bạn đừng bật nhạc trẻ", "Mình không muốn nghe nhạc trẻ",
                "Nhắn Lan là bật giùm tôi nhạc thiền", "Nhập mình muốn nghe nhạc trẻ",
                "Could you not play any workout music?", "Mở nhạc trẻ rồi nhắn Nam",
                "Mở nhạc trẻ trên Spotify", "Bật giùm tôi nhạc OTP 123456",
                "Tôi muốn nghe nhạc trẻ và gọi Nam", "Nghe nhạc gì thì tốt?"}) {
            assertSame(phrase, phrase, NaturalPhrases.rewrite(phrase));
        }
    }

    @Test public void deviceQuestionsStayLocal() {
        for (String phrase : new String[]{"Cho mình hỏi pin còn lại bao nhiêu phần trăm?",
                "Jovi ơi, bạn có thể kiểm tra pin máy còn nhiu vậy?",
                "How much charge do I have left?", "Can you check my battery percentage?"})
            assertTrue(phrase, DeviceInput.isBattery(normalize(phrase)));
        for (String phrase : new String[]{"Could you check my current media volume?",
                "Cho mình hỏi mức âm lượng máy đang ở mức bao nhiêu phần trăm?"})
            assertEquals(phrase, VOLUME_READ, DeviceInput.parse(normalize(phrase)).kind());
        assertEquals(QuestionRoute.TIME, QuestionRoute.classify(normalize("Could you tell me what time it is right now?")));
        assertEquals(QuestionRoute.DATE, QuestionRoute.classify(normalize("Cho tôi hỏi hôm nay là thứ mấy vậy?")));
    }
}

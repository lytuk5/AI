package vn.jovi.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import static org.junit.Assert.*;

/** Transcribed speech, not recordings. Exercise the same request boundary as a fresh command. */
@RunWith(Parameterized.class)
public class SpokenQuestionsTest {
    private final String phrase;
    private final String expected;

    public SpokenQuestionsTest(String phrase, String expected) {
        this.phrase = phrase;
        this.expected = expected;
    }

    private static void add(List<Object[]> cases, String intent, String[] prefixes, String... questions) {
        for (String question : questions) {
            for (String prefix : prefixes) cases.add(new Object[]{prefix + question + "?", intent});
        }
    }

    @Parameterized.Parameters(name="{index} {1} {0}")
    public static List<Object[]> examples() {
        List<Object[]> cases = new ArrayList<>();
        String[] vi = {"", "Jovi ơi, ", "Cho mình hỏi chút, ", "Coi giùm tui ", "Xem hộ tớ "};
        add(cases, "TIME", vi, "giờ ni mấy giờ rồi rứa", "bây giờ mấy giờ rồi nhỉ", "hiện giờ là mấy giờ vậy ta",
                "lúc này mấy giờ mấy phút", "mấy giờ rồi hén", "giờ là mấy giờ rồi thế nhỉ",
                "mấy giờ rồi vậy ạ", "bây giờ mấy giờ rồi ha");
        add(cases, "DATE", vi, "hôm ni là thứ mấy rứa", "bữa ni thứ chi", "bữa nay là ngày nhiêu vậy ta",
                "nay thứ mấy rồi nhỉ", "hôm nay là ngày mấy tháng mấy", "thứ mấy rồi hén",
                "hom ni thu may rua", "nay là ngày bao nhiu rồi");
        add(cases, "BATTERY", vi, "máy tui còn được bao nhiêu phần trăm pin", "pin máy ni còn bao nhiêu rứa",
                "máy còn nhiu pin vậy ta", "điện thoại còn lại mấy phần trăm pin", "máy của tớ còn bao nhiêu phần trăm nhỉ",
                "pin bây giờ còn được bao nhiêu phần trăm", "pin máy em giờ còn nhiu vậy", "pin may ni con bao nhieu phan tram rua");
        add(cases, "VOLUME", vi, "loa máy ni đang ở mức mấy rứa", "âm lượng để mức bao nhiêu nhỉ",
                "giờ âm lượng máy tui đang để bao nhiêu", "tiếng loa đang mở mức mấy vậy ta",
                "loa đang bật ở mức mấy", "âm lượng hiện giờ là bao nhiêu phần trăm", "loa máy đang mở bao nhiu",
                "mức âm lượng máy của tớ đang ở mức nào");
        String[] en = {"", "Hey, ", "Jovi, ", "Um, ", "Well, "};
        add(cases, "TIME", en, "what's the local time", "could you tell me the current time", "do you have the time");
        add(cases, "DATE", en, "what day of the week is it", "what date is it today", "would you mind telling me today's date");
        add(cases, "BATTERY", en, "how much charge does my phone have left", "what percentage is my battery at",
                "what's my phone’s battery level right now", "how much battery power is remaining");
        add(cases, "VOLUME", en, "how loud is my phone", "what level is the media volume set to", "what is my volume at right now");
        add(cases, "INTRO", en, "what should I call you", "what can I call you");
        add(cases, "HELP", en, "what can you help me with", "what commands can I use");
        add(cases, "HELP", new String[]{""}, "cậu có những tính năng nào thế", "bạn giúp được mình những gì nhỉ", "em làm được chi rứa");
        add(cases, "INTRO", new String[]{""}, "em tên chi rứa", "bạn tên là gì vậy ạ", "cậu là ai thế nhỉ");
        add(cases, "KEEP", new String[]{""}, "đừng xem pin máy ni còn bao nhiêu", "ghi chú hôm ni thứ mấy",
                "không cho biết giờ", "đọc mã PIN máy của tôi", "nhắn Lan là pin máy tui còn bao nhiêu",
                "gõ mấy giờ rồi rứa", "mấy giờ rồi và gọi Nam", "bây giờ mấy giờ ở Tokyo",
                "giờ ni mấy giờ rồi, nhắn cho Tuấn", "giảm âm lượng rồi báo mức pin",
                "loa máy nào tốt", "pin máy ni còn bao lâu mới đầy", "tại sao pin máy ni nhanh hết",
                "hôm nay là ngày giỗ ai", "bữa nay thứ mấy rồi mai thứ mấy", "thứ mấy đi học",
                "em tên gì trong danh bạ", "hỏi xem mã pin máy em", "coi giùm tui số điện thoại của chị",
                "độ sáng máy ni đang ở mức mấy", "tôi nói nhầm, đừng bật nhạc", "bạn ơi đừng tăng tiếng",
                "do not check the battery percentage", "what time is it in Paris", "what day is it tomorrow",
                "what volume level is safe", "can you tell me my battery password", "what should I call you and email it",
                "don't tell me the current time", "what's the date of my appointment", "my battery level is 32 percent",
                "what is the battery level of my laptop", "how loud is it outside", "what is her name",
                "write down what time is it", "read my PIN", "can you tell me what time my train leaves",
                "could you tell me my battery level and turn on the flashlight", "set the date", "set the time");
        return cases;
    }

    @Test public void matchesOnlyTheIntendedLocalHandler() {
        String request = CommandSession.request(phrase);
        String result = NaturalPhrases.rewrite(request);
        if ("KEEP".equals(expected)) {
            assertSame(phrase, request, result);
            return;
        }
        String folded = CommandParser.foldAccents(request.toLowerCase(Locale.ROOT));
        assertEquals(phrase, result, NaturalPhrases.rewrite(folded));
        assertFalse(phrase, CommandSession.simpleLaunch(result));
        assertFalse(phrase, YouTubeSearch.recognizes(result));
        assertEquals(phrase, result, NaturalPhrases.rewrite(result));
        if ("BATTERY".equals(expected)) assertTrue(phrase, DeviceInput.isBattery(result));
        else if ("VOLUME".equals(expected))
            assertEquals(phrase, DeviceInput.Kind.VOLUME_READ, DeviceInput.parse(result).kind());
        else assertEquals(phrase, QuestionRoute.valueOf(expected), QuestionRoute.classify(result));
    }
}

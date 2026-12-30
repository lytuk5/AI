package vn.jovi.assistant;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.Assert.*;

public class SpokenRevisionTest {
    @Test public void correctionExampleUsesOnlyTheLastTargetAndRequiresSeparateApproval() {
        var plan = SpokenRevision.parse("Mở YouTube, à không, mở Facebook");
        assertEquals("Facebook", plan.steps().get(0).app());
        var gate = new CommandSession.Confirmation();
        var ran = new ArrayList<String>();
        plan.run(gate, () -> 100L, step -> {
            ran.add(step.app());
            return new DeviceCommands.Result(true, "ok");
        }, (index, report) -> assertEquals(Integer.valueOf(0), index), report -> {});
        assertTrue(ran.isEmpty());
        assertTrue(gate.pending());
        assertTrue(gate.consume("xác nhận", 150L));
        assertFalse(gate.consume("xác nhận", 159L));
        assertEquals(List.of("Facebook"), ran);
    }

    @Test public void neverExtractAnActionFromADraftOrAmbiguousTail() {
        for (String before : List.of("Nhắn An là mở YouTube", "Ghi chú mở YouTube", "Hãy viết mở YouTube",
                "Đừng mở YouTube", "gọi mẹ", "xác nhận", "Tại sao mở YouTube", "đọc màn hình")) {
            assertNull(before, SpokenRevision.parse(before + ", à không, mở Facebook"));
        }
        for (String tail : List.of("", "hủy", "xác nhận", "mở ngân hàng", "mở Zalo Pay", "mở MoMo",
                "mở Facebook rồi gọi mẹ", "gửi tin", "bật đèn pin", "mở Facebook à không mở Zalo",
                "đừng mở Facebook", "mở Facebook?", "mở Facebook thôi hủy")) {
            var plan = SpokenRevision.parse("mở youtube à không " + tail);
            assertTrue(tail, plan.cancelled());
            assertTrue(tail, plan.steps().isEmpty());
        }
    }

    @Test public void publicCityAliasesAndColloquialTranscripts() {
        assertEquals("Hà Nội", WeatherContext.forecastCity("thoi tiet o hn"));
        assertEquals("Đà Nẵng", WeatherContext.forecastCity("Weather in Danang"));
        assertEquals("Buôn Ma Thuột", WeatherContext.forecastCity("Thời tiết Ban Mê Thuột"));
        assertEquals("Phú Quốc", WeatherContext.forecastCity("Nhiệt độ ở đảo Phú Quốc"));
        assertNull(SpokenLocation.city("hn va hue"));
        assertEquals("mấy giờ rồi", NaturalPhrases.rewrite("Giờ ni mấy giờ rứa hè?"));
        assertEquals("pin còn bao nhiêu", NaturalPhrases.rewrite("cho tui coi pin con nhiu vay hen"));
        assertEquals("tăng âm lượng", NaturalPhrases.rewrite("Chỉnh lớn tiếng lên một chút xíu nghen"));
        assertEquals("giảm âm lượng", NaturalPhrases.rewrite("van nho tieng lai mot ti xiu hen"));
        assertEquals("Facebook", AppNames.alias("phây bút"));
        assertEquals("YouTube", AppNames.alias("giu túb"));
        for (String question : List.of("Mở YouTube là gì", "Mở Facebook hả", "Mở Zalo có sao không",
                "Mở Telegram, thôi hủy", "Mở YouTube à không", "mở Facebook?")) {
            assertFalse(question, CommandSession.simpleLaunch(question));
        }
    }
}

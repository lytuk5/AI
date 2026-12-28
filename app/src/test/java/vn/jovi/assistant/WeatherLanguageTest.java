package vn.jovi.assistant;

import java.util.Locale;
import org.junit.Test;
import static org.junit.Assert.*;

public class WeatherLanguageTest {
    private static void forecast(String city, int day, String... examples) {
        for (String text : examples) {
            assertTrue(text, WebSummary.weather(text));
            assertEquals(text, QuestionRoute.ONLINE, QuestionRoute.classify(text));
            assertEquals(text, city, WeatherContext.forecastCity(text));
            assertEquals(text, day, WeatherContext.dayIndex(text));
        }
    }

    @Test public void naturalVietnameseOrderAndPoliteness() {
        forecast("huế", 0, "Mưa ở Huế không", "Ở Huế mưa không?", "Có mưa ở Huế không?",
                "Thời tiết ở Huế được không?", "Nhiệt độ ở Huế hôm nay là bao nhiêu?",
                "Cho mình biết thời tiết ở Huế như thế nào nhé", "Huế có nóng không?", "Ở Huế bao nhiêu độ C?");
        forecast("hà nội", 1, "Mai trời có mưa ở Hà Nội không?", "Hà Nội có mưa vào ngày mai không?",
                "Ngày mai, Hà Nội có lạnh không?", "Hà Nội mai mấy độ?", "Hà Nội sẽ có mưa ngày mai không?");
        forecast("đà nẵng", 2, "Ngày kia ở Đà Nẵng có nắng không?", "Nhiệt độ Đà Nẵng ngày mốt",
                "Đà Nẵng ngày kia có mưa không?");
        forecast("da lat", 1, "Jovi, ngay mai mua o da lat khong");
        assertEquals("vi", WebSummary.language("o hue mua khong", Locale.US));
    }

    @Test public void cityPrefixesAndPlaceNamesSurviveNormalization() {
        forecast("Hồ Chí Minh", 0, "Thời tiết ở TP.HCM", "thoi tiet o tp hcm", "Thời tiết TPHCM",
                "Thời tiết ở TP. HCM", "Thời tiết Sài Gòn");
        forecast("hồ chí minh", 1, "Thời tiết ở TP. Hồ Chí Minh ngày mai", "Mai ở Thành phố Hồ Chí Minh có mưa không?");
        forecast("đà nẵng", 0, "Trời ở TP Đà Nẵng có mưa không?", "Thời tiết TP. Đà Nẵng", "Thời tiết ở Đà Nẵng");
        forecast("thủ đức", 0, "Thời tiết ở thành phố Thủ Đức");
        forecast("mỹ tho", 0, "Thời tiết ở Mỹ Tho?");
        forecast("huế", 0, "thời tiết ở TP. Huế");
        forecast("chiang mai", 1, "Weather in Chiang Mai tomorrow");
        forecast("hội an", 1, "Hội An mai có mưa không?");
        forecast("phú quốc", 1, "Mai Phú Quốc có mưa không?");
        forecast("ninh bình", 1, "Thời tiết Ninh Bình mai thế nào?");
        forecast("sơn la", 1, "Mai Sơn La có nóng không?");
    }

    @Test public void englishForecastsWithoutQuestionMarks() {
        forecast("paris", 0, "Is it raining in Paris", "What’s the weather like in Paris today?",
                "How hot is it in Paris", "Paris weather now", "What's the current temperature in Paris?");
        forecast("tokyo", 1, "Will it be sunny in Tokyo tomorrow", "Will it rain tomorrow in Tokyo?",
                "Weather in Tokyo for tomorrow", "What will the temperature be tomorrow in Tokyo?",
                "What will the weather be like in Tokyo tomorrow", "Is it going to rain in Tokyo tomorrow?");
        forecast("new york", 2, "Weather forecast for New York the day after tomorrow",
                "The day after tomorrow, will it rain in New York?");
        assertEquals("en", WebSummary.language("Đà Nẵng weather tomorrow", Locale.forLanguageTag("vi")));
    }

    @Test public void unsupportedTimesAndAmbiguousQueriesAskForClarification() {
        for (String text : new String[]{"Thời tiết ở Đà Nẵng chiều nay", "Thời tiết ở Hải Phòng tối nay",
                "Nhiệt độ Hà Nội buổi tối", "Thời tiết buổi sáng ở Đà Lạt",
                "Thời tiết Hà Nội ngày mai lúc 7 giờ", "Thời tiết Cần Thơ thứ 2", "Weather in Berlin tonight",
                "Weather tomorrow morning in London", "Weather now and tomorrow in New York",
                "Thời tiết ở Huế hôm nay và ngày mai", "Thời tiết Hà Nội ngày mai buổi sáng"}) {
            assertTrue(text, WebSummary.weather(text));
            assertEquals(text, -1, WeatherContext.dayIndex(text));
            assertEquals(text, "", WeatherContext.forecastCity(text));
        }
        for (String text : new String[]{"Thời tiết Đà Lạt và Nha Trang", "Thời tiết Huế hay Hà Nội?",
                "Weather in Paris or London", "Weather in Paris, London", "Thời tiết ở đây", "Thời tiết ở đâu",
                "Weather at my place", "Weather near me", "What's the weather like?", "Ngày mai có mưa không",
                "Weather outside", "Thời tiết ở nhà", "Weather in my country",
                "Thời tiết ở Hà Nội và gửi OTP", "Thời tiết ở Quận 7", "Thời tiết ở nhà mình",
                "Weather in Paris, send a text", "Thời tiết ở TP.HCM và ở TP Cần Thơ?"}) {
            assertEquals(text, "", WeatherContext.forecastCity(text));
        }
    }

    @Test public void avoidConceptsDevicesFinanceAndTranslations() {
        for (String text : new String[]{"Tại sao trời có mưa?", "Giải thích khái niệm thời tiết",
                "Thời tiết khác khí hậu như thế nào?", "Thời tiết là như thế nào?",
                "Dịch câu thời tiết ngày mai", "Nhiệt độ cơ thể hiện tại của em", "Nhiệt độ sôi của nước",
                "Máy đo nhiệt độ", "Hôm nay bạn có mua không?", "Bạn đi Đà Nẵng không?",
                "How does weather forecasting work?", "What is weather?", "Sales forecast for tomorrow",
                "Translate the weather today", "What is the boiling temperature of water?",
                "Nhiệt độ của pin hôm nay", "Thời tiết ảnh hưởng đến giao thông thế nào?",
                "What is the temperature of the sun?", "Room temperature in Celsius"}) {
            assertFalse(text, WebSummary.weather(text));
            assertEquals(text, "", WeatherContext.forecastCity(text));
        }
    }

    @Test public void contextCanChangeCityPreserveDayAndResetToNow() {
        var context = new WeatherContext();
        var dialogue = new ShortDialogue();
        context.resolve("Thời tiết ở Hà Nội ngày mai", 100);
        forecast("hà nội", 1, context.resolve("Có nóng không?", 200));
        forecast("huế", 1, context.resolve(dialogue.resolve("Còn Huế thì sao?", 300), 300));
        forecast("huế", 2, context.resolve("Còn ngày kia có mưa không?", 400));
        forecast("chiang mai", 2, context.resolve("What about Chiang Mai?", 500));
        forecast("chiang mai", 0, context.resolve("How about right now?", 600));
        forecast("new york", 1, context.resolve("What about New York tomorrow?", 700));
        forecast("new york", 1, context.resolve("Will it be cold?", 800));
        String unrelated = "Còn giá vàng thì sao?";
        assertEquals(unrelated, context.resolve(unrelated, 900));
        assertEquals("Còn ngày mai?", context.resolve("Còn ngày mai?", 1000));
        assertEquals(QuestionRoute.NONE, QuestionRoute.classify("What about Paris?"));
    }

    @Test public void shortCityAnswerCompletesOnlyAnExplicitMissingPlace() {
        var context = new WeatherContext();
        context.resolve("Thời tiết ngày mai?", 5);
        forecast("huế", 1, context.resolve("Huế", 6));
        assertEquals("Có mua không?", context.resolve("Có mua không?", 7));
        assertEquals("Còn ngày mai?", context.resolve("Còn ngày mai?", 8));
        context.resolve("Weather tomorrow?", 9);
        String resolved = context.resolve("London", 10);
        forecast("london", 1, resolved);
        assertEquals("en", WebSummary.language(resolved, Locale.forLanguageTag("vi")));
        context.resolve("Weather in London next week", 11);
        assertEquals("Paris", context.resolve("Paris", 12));
        context.resolve("Ngày mai có mưa không?", 13);
        assertEquals("Gọi mẹ", context.resolve("Gọi mẹ", 14));
        assertEquals("Huế", context.resolve("Huế", 15));
        context.resolve("Thời tiết hôm nay", 16);
        assertEquals("Đà Nẵng", context.resolve("Đà Nẵng", 120_016));
    }
}

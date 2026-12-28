package vn.jovi.assistant;

import org.junit.Test;

import java.util.Locale;

import static org.junit.Assert.*;

public class WeatherContextTest {
    @Test public void saigonFollowUpKeepsCityAndDayWithoutChangingOriginalQuestion() {
        var context = new WeatherContext();
        String question = "Jovi, thời tiết hôm nay ở Sài Gòn thế nào?";
        assertEquals(question, context.resolve(question, 100));
        String next = context.resolve("Còn ngày mai?", 200);
        assertEquals(QuestionRoute.ONLINE, QuestionRoute.classify(next));
        assertEquals("hồ chí minh", WeatherContext.forecastCity(next));
        assertEquals(1, WeatherContext.dayIndex(next));
        assertEquals(1, WeatherContext.dayIndex(context.resolve("Có mưa không?", 300)));
        assertEquals(2, WeatherContext.dayIndex(context.resolve("Ngày mốt thì sao?", 400)));
        assertEquals(0, WeatherContext.dayIndex(context.resolve("Hôm nay?", 500)));
    }

    @Test public void parsesThreeDaysAndChangesCity() {
        var context = new WeatherContext();
        context.resolve("Ngày kia Đà Nẵng có mưa không?", 1);
        assertEquals("đà nẵng", WeatherContext.forecastCity(context.resolve("Mấy độ?", 2)));
        context.resolve("What is the weather in New York tomorrow?", 3);
        String next = context.resolve("How about the day after tomorrow?", 4);
        assertEquals("new york", WeatherContext.forecastCity(next));
        assertEquals(2, WeatherContext.dayIndex(next));
        assertEquals(QuestionRoute.ONLINE, QuestionRoute.classify(next));
        assertEquals("en", WebSummary.language(next, Locale.forLanguageTag("vi")));
        assertEquals(2, WeatherContext.dayIndex(context.resolve("Will it rain?", 5)));
        assertEquals(0, WeatherContext.dayIndex(context.resolve("What about today?", 6)));
        assertEquals("đà nẵng", WeatherContext.forecastCity("Thời tiết ngày kia ở Đà Nẵng"));
        assertEquals("hà nội", WeatherContext.forecastCity("Ngày mốt Hà Nội có mưa không?"));
    }

    @Test public void forgetsOnExpiryResetClockRollbackAndInterruption() {
        var context = new WeatherContext();
        String first = "Thời tiết Hà Nội";
        String follow = "Còn ngày mai?";
        assertEquals(follow, context.resolve(follow, 1));
        assertEquals(QuestionRoute.NONE, QuestionRoute.classify(follow));
        context.resolve(first, 2);
        assertEquals(follow, context.resolve(follow, 120002));
        context.resolve(first, 100);
        assertEquals(follow, context.resolve(follow, 99));
        context.resolve(first, 100);
        context.clear();
        assertEquals(follow, context.resolve(follow, 101));
        for (String text : new String[]{"Hủy", "Tại sao trời mưa?", "Mở YouTube", "Gọi Mai",
                "Đặt báo thức ngày mai", "OTP 123456", "Thời tiết ở nhà tôi", "thời tiết near me",
                "Ngày mai gửi tin nhắn", "Thời tiết ở đâu?", "Mở ứng dụng thời tiết ở Hà Nội"}) {
            context.resolve(first, 200);
            assertEquals(text, context.resolve(text, 201));
            assertEquals(text, follow, context.resolve(follow, 202));
        }
    }

    @Test public void maiWithinAPlaceIsNotADate() {
        for (String place : new String[]{"Mai Châu", "Mai Sơn", "Hoàng Mai", "Chiang Mai", "Bạch Mai", "Mai Dịch"}) {
            String name = place.toLowerCase(Locale.ROOT);
            String question = "Thời tiết ở " + place + "?";
            assertEquals(name, WebSummary.city(question));
            assertEquals(0, WeatherContext.dayIndex(question));
            assertFalse(WebSummary.tomorrow(question));
            assertEquals(name, WeatherContext.forecastCity(question.replace("?", " ngày mai?")));
            assertEquals(1, WeatherContext.dayIndex("Ngày mai " + place + " có mưa không?"));
            assertEquals(name, WeatherContext.forecastCity("Ngày mai " + place + " có mưa không?"));
            assertEquals(name, WeatherContext.forecastCity("Weather in " + place + " the day after tomorrow"));
        }
    }

    @Test public void keepPlaceInFollowUpAndHandleSeparateMai() {
        var context = new WeatherContext();
        context.resolve("Thời tiết ở Mai Châu hôm nay?", 40);
        String follow = context.resolve("Còn ngày mai?", 41);
        assertEquals("mai châu", WeatherContext.forecastCity(follow));
        assertEquals(1, WeatherContext.dayIndex(follow));
        assertEquals("hoàng mai", WeatherContext.forecastCity("Thời tiết Hoàng Mai mai thế nào?"));
        assertEquals(1, WeatherContext.dayIndex("Thời tiết Hoàng Mai mai thế nào?"));
        assertEquals("chiang mai", WeatherContext.forecastCity("Weather in Chiang Mai tomorrow"));
        assertEquals("hà nội", WeatherContext.forecastCity("Hà Nội mai có mưa không?"));
        assertEquals("hà nội", WeatherContext.forecastCity("Mai Hà Nội có mưa không?"));
        assertEquals(1, WeatherContext.dayIndex("Mai Hà Nội có mưa không?"));
        assertEquals("", WeatherContext.forecastCity("Thời tiết ở Mai Châu hôm nay và ngày mai"));
    }

    @Test public void rejectsUnsafeAmbiguousOrUnsupportedForecasts() throws Exception {
        for (String text : new String[]{"Thời tiết ở nhà tôi", "Thời tiết ở địa chỉ của mình",
                "Thời tiết ở đây", "Weather near me", "Weather at my location", "Weather here",
                "Thời tiết hôm nay và ngày mai ở Hà Nội", "Weather in London next week",
                "Thời tiết ở Hà Nội hôm qua", "Thời tiết ở Hà Nội OTP 123456"}) {
            assertEquals(text, "", WeatherContext.forecastCity(text));
        }
        assertNull(WebAnswers.forecast(null, "London", "en", -1, Locale.US));
        assertNull(WebAnswers.forecast(null, "London", "en", 3, Locale.US));
    }
}

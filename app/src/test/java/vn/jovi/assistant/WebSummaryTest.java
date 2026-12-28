package vn.jovi.assistant;

import org.junit.Test;
import java.util.Arrays;
import java.util.Locale;
import static org.junit.Assert.*;

public class WebSummaryTest {
    @Test public void reducesSearchTermsWithoutLosingAccents() {
        assertEquals("trí tuệ nhân tạo", WebSummary.terms("Jovi Jovi Trí tuệ nhân tạo là gì?"));
        assertEquals("Hà Nội", WebSummary.terms("ha noi o dau?"));
        assertEquals("capital of france", WebSummary.terms("What is the capital of France?"));
        assertEquals("thủ đô Việt Nam", WebSummary.terms("thu do viet nam la gi"));
        assertEquals("", WebSummary.terms("Giá vàng hôm nay bao nhiêu?"));
        assertEquals("vi", WebSummary.language("Tại sao trời mưa?", Locale.US));
        assertEquals("en", WebSummary.language("What is artificial intelligence?", Locale.forLanguageTag("vi")));
    }

    @Test public void limitsForecastQueriesToAnExplicitCity() {
        assertFalse(WebSummary.weather("Tại sao trời mưa?"));
        assertFalse(WebSummary.weather("Thời tiết là gì?"));
        assertTrue(WebSummary.weather("Thời tiết hôm nay ở Hà Nội?"));
        assertEquals("hà nội", WeatherContext.forecastCity("Thời tiết hôm nay ở Hà Nội?"));
        assertEquals("đà nẵng", WeatherContext.forecastCity("Ngày mai Đà Nẵng có mưa không?"));
        assertEquals("Hồ Chí Minh", WeatherContext.forecastCity("Thời tiết TPHCM hôm nay"));
        assertEquals("new york", WeatherContext.forecastCity("What is the weather in New York tomorrow?"));
        assertEquals("", WeatherContext.forecastCity("Hôm nay trời có mưa không?"));
        assertEquals("", WeatherContext.forecastCity("weather near me"));
        assertEquals("", WeatherContext.forecastCity("Thời tiết"));
    }

    @Test public void ranksAndAttributesOnlyRelevantCompleteSentences() {
        var a = new WebSummary.Article(10, 3, "Thủ đô Việt Nam",
                "Thủ đô Việt Nam là thành phố Hà Nội. Đây là danh sách các kinh đô.");
        var b = new WebSummary.Article(2, 1, "Đô thị Việt Nam", "Một câu về đô thị và đường phố.");
        var c = new WebSummary.Article(24, 2, "Tỉnh", "Không có nội dung nào ở đây.");
        String result = WebSummary.summarize("thủ đô Việt Nam", "vi", Arrays.asList(b, c, a));
        assertTrue(result.startsWith("Thủ đô Việt Nam là thành phố Hà Nội."));
        assertTrue(result.contains("https://vi.wikipedia.org/?curid=10"));
        assertFalse(result.contains("curid=2"));
        assertFalse(result.contains("danh sách"));
        assertNull(WebSummary.summarize("Hành tinh sao Mộc", "vi", Arrays.asList(a, b, c)));
    }

    @Test public void omitsDuplicateOrTruncatedExcerpts() {
        String sentence = "Paris is the capital of France.";
        var a = new WebSummary.Article(12, 1, "Paris", sentence + " " + sentence + " Paris is a...");
        String result = WebSummary.summarize("paris", "en", Arrays.asList(a));
        assertEquals(sentence, GeminiQuestion.spokenAnswer(result));
        assertTrue(result.contains("Sources: Wikipedia"));
        assertNull(WebSummary.summarize("Paris", "en",
                Arrays.asList(new WebSummary.Article(1, 1, "Paris", "Paris may refer to many places."))));
    }

    @Test public void guardsCancelledJobsBeforeOpeningASocket() {
        WebRequest req = new WebRequest(() -> false);
        req.cancel();
        assertThrows(InterruptedException.class, () -> req.json("https://example.invalid/", null));
    }

    @Test public void unrelatedCapitalPunishmentArticleNeverWins() {
        var a = new WebSummary.Article(10, 1, "Capital punishment in France", "Capital punishment in France was abolished.");
        var b = new WebSummary.Article(11, 2, "List of capitals of France", "The capital of France is Paris.");
        String result = WebSummary.summarize("capital of france", "en", Arrays.asList(a, b));
        assertEquals("The capital of France is Paris.", GeminiQuestion.spokenAnswer(result));
        assertFalse(result.contains("punishment"));
    }
}

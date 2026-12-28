package vn.jovi.assistant;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class HistoryLogicTest {
    private static final String SOURCE = "\n\nSources: Reference https://example.org/public";
    @Test public void preservesPublicWikipediaAttribution() {
        String reply = WebSummary.summarize("Paris", "en", List.of(
                new WebSummary.Article(12345678, 1, "Paris", "Paris is the capital of France.")));
        var result = QuestionResult.sourced(reply);
        assertTrue(result.archivable());
        assertTrue(result.text().contains("CC BY-SA 4.0"));
        assertTrue(result.text().contains("?curid=12345678"));
        assertTrue(SensitiveData.privateQuery(reply));
    }
    @Test public void forecastsAllowValidDateButNoPersonalNumbers() {
        String example = "Hà Nội (2026-12-28). Lúc 12:30, 25,1°C, độ ẩm 80%. Dự báo từ 20,1 đến 28,2°C."
                + "\n\nNguồn: Open-Meteo https://open-meteo.com/";
        assertTrue(QuestionResult.sourced(example).archivable());
        assertFalse(QuestionResult.sourced(example.replace("28).","39).")).archivable());
        assertFalse(QuestionResult.sourced(example.replace("Hà Nội","0901234567")).archivable());
    }
    @Test public void messagesAndErrorsAreNeverStored() {
        assertFalse(QuestionResult.message("No connection").archivable());
        assertFalse(QuestionResult.message("Paris" + SOURCE).archivable());
        assertFalse(QuestionResult.sourced("No answer").archivable());
        assertFalse(QuestionResult.sourced("Hello\n\nSources: ").archivable());
    }
    @Test public void screensProseAndSourcesSeparately() {
        assertTrue(QuestionResult.sourced("Main point.\nMore detail." + SOURCE).archivable());
        assertTrue(QuestionResult.sourced("Public information. ".repeat(90) + SOURCE).archivable());
        for (String bad : List.of("Mật khẩu", "My email", "OTP 1234", "https://other.example", "abc@example.com",
                "secret=123456", "code\n123456", "text\n\nSources: hidden", "1234567", "x".repeat(3300)))
            assertFalse(bad,QuestionResult.sourced(bad + SOURCE).archivable());
        for (String bad : List.of("http://bad.example", "https://example.org/?token=abc", "https://example.org/%40me",
                "https://example.org/?q=0901234567", "https://example.org/%0a", "file:///tmp/x"))
            assertFalse(bad, QuestionResult.sourced("Paris\n\nNguồn: Paris " + bad).archivable());
    }
    @Test public void greetsOnlyAnExactLocalDisplayName() {
        assertTrue(QuestionRoute.greetsAssistant("hello Aurora", "Aurora"));
        assertTrue(QuestionRoute.greetsAssistant("Chào, Trà My!", "Trà My"));
        assertTrue(QuestionRoute.greetsAssistant("Xin chao bao","Bảo"));
        assertTrue(QuestionRoute.greetsAssistant("Hi A.1", "A.1"));
        for (String bad : List.of("call Aurora","hello Aurora send sms","hello","hello Auroras","chào Nova"))
            assertFalse(bad,QuestionRoute.greetsAssistant(bad,"Aurora"));
        assertFalse(QuestionRoute.greetsAssistant("hi Ab1","A.1"));
    }
}

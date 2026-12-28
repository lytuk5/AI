package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class LookupDefenseTest {
    @Test public void linksMustHavePublicDomainSyntax() {
        for (String link : new String[]{"https://localhost", "https://a.local", "https://127.0.0.1/",
                "https://a.example:443/", "https://a.example/%0D", "https://a.example/\u202e",
                "https://user@host.example", "http://source.example"}) assertNull(link, WebAnswers.safeLink(link));
        String url = "https://news.example/post?a=1&b=2";
        assertEquals(url, WebAnswers.safeLink(url));
    }

    @Test public void rejectsSensitiveAndInvalidRequestsBeforeNetwork() throws Exception {
        for (String q : new String[]{"Số hộ chiếu", "my passport", "refresh token", "token=abc",
                "Bearer abcdefghi", "test\u0000", "github_pat_abcdefghijkl"}) assertTrue(q, SensitiveData.privateQuery(q));
        assertNull(WebAnswers.wikipedia(null, "Paris", "fake.invalid/"));
        assertNull(WebAnswers.forecast(null, "Paris", "en&extra=x", 0, java.util.Locale.US));
        assertThrows(WebRequest.HttpError.class, () -> new WebRequest(() -> false).json("http://invalid.example/", null));
    }
}

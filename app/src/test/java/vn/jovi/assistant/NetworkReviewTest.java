package vn.jovi.assistant;

import org.junit.Test;

import java.net.URI;
import java.nio.charset.CharacterCodingException;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.*;

public final class NetworkReviewTest {
    @Test public void turningLookupBackOnDoesNotReviveAPreviousGrant() {
        var enabled = new AtomicBoolean(true);
        WebRequest old = new WebRequest(QuestionSettings.permission(enabled::get));
        assertTrue(old.permitted());
        enabled.set(false);
        QuestionSettings.invalidate();
        enabled.set(true);
        assertFalse(old.permitted());
        assertTrue(QuestionSettings.permission(enabled::get).getAsBoolean());
    }

    @Test public void cancellationStillSuppressesCallbacksAfterWorkerCompletion() throws Exception {
        var request = new WebRequest(() -> true);
        var task = request.start("test", () -> null);
        task.get(2, java.util.concurrent.TimeUnit.SECONDS);
        task.cancel(true);
        assertFalse(request.permitted());
    }

    @Test public void onlyTheApprovedProviderAndRoutesMayReceiveData() {
        String proxy = "https://qa.example/jovi/v1/question";
        URI wiki = URI.create("https://vi.wikipedia.org/w/api.php?format=json");
        assertTrue(WebRequest.allowedDestination(wiki, false, ""));
        assertFalse(WebRequest.allowedDestination(wiki, false, proxy));
        assertFalse(WebRequest.allowedDestination(wiki, true, ""));
        assertTrue(WebRequest.allowedDestination(URI.create(proxy), true, proxy));
        assertTrue(WebRequest.allowedDestination(URI.create(proxy).resolve("intent"), true, proxy));
        for (String other : new String[]{proxy + "?q=1", "https://qa.example/v1/question",
                "https://vi.wikipedia.org.other.example/w/api.php", "https://u@vi.wikipedia.org/w/api.php",
                "https://vi.wikipedia.org:444/w/api.php", "https://api.open-meteo.com/v1/other",
                "https://vi.wikipedia.org/w/api.php#x", "http://api.open-meteo.com/v1/forecast"}) {
            assertFalse(WebRequest.allowedDestination(URI.create(other), false, ""));
            assertFalse(WebRequest.allowedDestination(URI.create(other), true, proxy));
        }
        assertEquals("", IntentSuggestion.endpoint("https://generativelanguage.googleapis.com./v1/question"));
    }

    @Test public void revokedAccessStopsRequestsAndSubsequentForecastLeg() throws Exception {
        var enabled = new AtomicBoolean(true);
        WebRequest request = new WebRequest(enabled::get);
        request.checkAccess();
        enabled.set(false);
        assertFalse(request.permitted());
        assertThrows(WebRequest.AccessChanged.class,
                () -> request.json("https://api.open-meteo.com/v1/forecast", null));
        assertThrows(WebRequest.AccessChanged.class,
                () -> request.json("https://example.invalid/v1/question", new byte[]{1}));
        enabled.set(true);
        request.cancel();
        assertFalse(request.permitted());
    }

    @Test public void requiresUtf8JsonFromTheProvider() {
        assertTrue(WebRequest.acceptsType("application/json"));
        assertTrue(WebRequest.acceptsType("application/json ; charset=\"UTF-8\""));
        assertFalse(WebRequest.acceptsType("text/html"));
        assertFalse(WebRequest.acceptsType("application/json; charset=utf-16"));
        assertFalse(WebRequest.acceptsType(null));
    }

    @Test public void checksByteBudgetAndUtf8BeforeJsonParsing() {
        assertThrows(WebRequest.HttpError.class, () -> WebRequest.parse(new byte[65537]));
        assertThrows(CharacterCodingException.class, () -> WebRequest.parse(new byte[]{(byte) 0xC0, (byte) 0x80}));
        assertThrows(WebRequest.HttpError.class,
                () -> new WebRequest(() -> false).json("https://example.org/v1/question", new byte[8193]));
    }

    @Test public void boundsNestingWithoutTreatingQuotedBracketsAsJson() throws Exception {
        WebRequest.validateEnvelope("{\"answer\":\"Đúng, \\\" [ ] \\\\ # https:// \"}");
        for (String bad : new String[]{"[]", "{\"x\":" + "[".repeat(33) + "]".repeat(33) + "}",
                "{/* comment */}", "{'x':true}", "{\"x\":\"\u0000\"}", "{\"x\":\"bad}"})
            assertThrows(WebRequest.HttpError.class, () -> WebRequest.validateEnvelope(bad));
    }

    @Test public void providerTextMustBeBoundedAndUnambiguous() {
        assertTrue(WebAnswers.validAnswer("Hà Nội là thủ đô Việt Nam.\nThe capital is Hanoi."));
        for (String bad : new String[]{" ", "...", "🔒", "OK\u0000", "OK\u202E", "A\nNguồn: giả",
                "Sources： fake", "a".repeat(1801), "Open https://example.org"})
            assertFalse(bad, WebAnswers.validAnswer(bad));
    }

    @Test public void checksDatesAndPercentagesWithoutNumberCoercion() {
        assertTrue(WebAnswers.validForecastDate("2028-02-28", "2028-03-01", 2));
        assertTrue(WebAnswers.validForecastDate("2026-12-31", "2027-01-01", 1));
        assertFalse(WebAnswers.validForecastDate("2026-02-29", "2026-02-29", 0));
        assertFalse(WebAnswers.validForecastDate("2026-12-28", "2026-12-30", 1));
        assertEquals(80, WebAnswers.percent(80.0));
        assertEquals(0, WebAnswers.percent(0));
        for (Object bad : new Object[]{null, 42.2, -1, "30", 101, Double.NaN, 4294967297L})
            assertEquals(-1, WebAnswers.percent(bad));
    }

    @Test public void privateQueriesAndIntentDraftsStayLocal() {
        for (String q : new String[]{"AQ.Ab" + "x".repeat(30) + "?", "My diagnosis?", "Tên của tôi là gì?", "Hồ sơ bệnh án ở đâu?",
                "What is my name?", "Thời tiết nơi mình ở?", "What is my birthday?"}) {
            assertFalse(q, GeminiQuestion.usesNetwork(q));
            assertFalse(q, IntentSuggestion.allowed(q));
        }
        for (String q : new String[]{"Mở Zalo", "What is the location", "thông báo", "email", "pin %"})
            assertFalse(q, IntentSuggestion.allowed(q));
        assertTrue(IntentSuggestion.allowed("Nhạc để tập trung"));
        assertTrue(GeminiQuestion.usesNetwork("Thời tiết Đà Nẵng ngày mai"));
    }

    @Test public void intentUsesOnlyUnambiguousGatewayPaths() {
        for (String endpoint : new String[]{"https://a.example/x/../v1/question", "https://a.example/%2F/v1/question",
                "https://generativelanguage.googleapis.com/v1/question", "https://a.example:65536/v1/question", "https://a.example:0/v1/question"})
            assertEquals("", IntentSuggestion.endpoint(endpoint));
        assertEquals("https://a.example:8443/team/v1/intent",
                IntentSuggestion.endpoint("https://a.example:8443/team/v1/question"));
    }

    @Test public void explainsProxyFailuresWithLocalResources() {
        assertEquals(R.string.ai_invalid_question, GeminiQuestion.errorForStatus(400));
        assertEquals(R.string.ai_access_denied, GeminiQuestion.errorForStatus(401));
        assertEquals(R.string.ai_access_denied, GeminiQuestion.errorForStatus(403));
        assertEquals(R.string.ai_unavailable, GeminiQuestion.errorForStatus(502));
    }
}

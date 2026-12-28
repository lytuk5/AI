package vn.jovi.assistant;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.ByteBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;
import javax.net.ssl.HttpsURLConnection;

/** One cancellable lookup, with a shared deadline across geocoding and forecasts. */
final class WebRequest {
    static final class HttpError extends IOException {
        final int status;
        HttpError(int status) { this.status = status; }
    }

    private static final int MAX_BYTES = 65536;
    private static final Pattern JSON_TYPE = Pattern.compile(
            "(?i)application/json(?:\\s*;\\s*charset\\s*=\\s*(?:utf-8|\"utf-8\"))?");

    static boolean acceptsType(String type) {
        return type != null && JSON_TYPE.matcher(type.trim()).matches();
    }
    private final BooleanSupplier allowed;

    WebRequest(BooleanSupplier allowed) { this.allowed = allowed; }

    static WebRequest forLookup(android.content.Context context) {
        return new WebRequest(QuestionSettings.permission(
                () -> QuestionSettings.onlineEnabled(context) && WakeService.canHearCommand(context)));
    }

    static final class AccessChanged extends IOException {}

    boolean permitted() {
        return !cancelled && allowed.getAsBoolean();
    }

    void checkAccess() throws AccessChanged {
        if (!permitted()) throw new AccessChanged();
    }

    volatile boolean cancelled;
    private volatile HttpsURLConnection active;
    private long deadline;

    void cancel() {
        cancelled = true;
        HttpsURLConnection connection = active;
        // Android can perform network I/O during disconnect. Do not block the UI thread.
        if (connection != null) new Thread(connection::disconnect, "Jovi cancel").start();
    }

    FutureTask<Void> start(String name, Callable<Void> worker) {
        var task = new FutureTask<Void>(worker) {
            @Override public boolean cancel(boolean interrupt) {
                // The worker may have finished while the callback is still waiting on the UI thread.
                WebRequest.this.cancel();
                return super.cancel(interrupt);
            }
        };
        new Thread(task, name).start();
        return task;
    }

    private int remaining() throws InterruptedException, SocketTimeoutException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedException();
        int ms = (int) ((deadline - System.nanoTime()) / 1_000_000L);
        if (ms < 1) throw new SocketTimeoutException();
        return ms;
    }

    // Bind the destination to the provider shown in the consent dialog, including the route.
    static boolean allowedDestination(URI url, boolean post, String proxy) {
        if (post) {
            String intent = IntentSuggestion.endpoint(proxy);
            return !intent.isEmpty() && (proxy.equals(url.toString()) || intent.equals(url.toString()));
        }
        if (!proxy.isEmpty() || !"https".equals(url.getScheme()) || url.getRawAuthority() == null
                || url.getRawFragment() != null) return false;
        String path = url.getRawPath();
        return switch (url.getRawAuthority()) {
            case "vi.wikipedia.org", "en.wikipedia.org" -> "/w/api.php".equals(path);
            case "geocoding-api.open-meteo.com" -> "/v1/search".equals(path);
            case "api.open-meteo.com" -> "/v1/forecast".equals(path);
            default -> false;
        };
    }

    JSONObject json(String url, byte[] payload) throws Exception {
        boolean post = payload != null;
        boolean intent = post && url.endsWith("/v1/intent");
        int budget = intent ? 9000 : post ? 30000 : 16000;
        if (deadline == 0) deadline = System.nanoTime() + budget * 1_000_000L;
        remaining();
        URI endpoint = URI.create(url);
        if (!"https".equals(endpoint.getScheme()) || endpoint.getHost() == null
                || endpoint.getRawUserInfo() != null || endpoint.getRawFragment() != null
                || endpoint.getPort() == 0 || endpoint.getPort() > 65535
                || (post && endpoint.getRawQuery() != null)) throw new HttpError(400);
        if (post && payload.length > 8192) throw new HttpError(413);
        checkAccess();
        if (!allowedDestination(endpoint, post, BuildConfig.AI_ENDPOINT)) throw new HttpError(403);
        HttpsURLConnection connection = (HttpsURLConnection) endpoint.toURL().openConnection();
        active = connection;
        try {
            connection.setRequestMethod(post ? "POST" : "GET");
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(Math.min(intent ? 3000 : 6000, remaining()));
            connection.setReadTimeout(Math.min(intent ? 6000 : post ? 25000 : 8000, remaining()));
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("Cache-Control", "no-store");
            connection.setRequestProperty("User-Agent", "JoviAssistant/3.0 (Android; vn.jovi.assistant)");
            if (post) {
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(payload.length);
                checkAccess();
                try (var output = connection.getOutputStream()) {
                    checkAccess();
                    remaining();
                    output.write(payload);
                }
            }
            remaining();
            // GET transmits the query here. A forecast needs this check for both requests.
            checkAccess();
            int code = connection.getResponseCode();
            checkAccess();
            if (code != 200) throw new HttpError(code);
            String type = connection.getContentType();
            if (!acceptsType(type) || connection.getContentLengthLong() > MAX_BYTES) throw new HttpError(502);
            try (InputStream input = connection.getInputStream()) {
                var bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[4096];
                for (int count; (count = input.read(buffer)) != -1; ) {
                    remaining();
                    checkAccess();
                    if (bytes.size() + count > MAX_BYTES) throw new HttpError(502);
                    bytes.write(buffer, 0, count);
                }
                remaining();
                checkAccess();
                return parse(bytes.toByteArray());
            }
        } finally {
            active = null;
            connection.disconnect();
        }
    }

    static JSONObject parse(byte[] bytes) throws Exception {
        if (bytes.length == 0 || bytes.length > MAX_BYTES) throw new HttpError(502);
        String body = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString();
        validateEnvelope(body);
        var parser = new JSONTokener(body);
        var object = new JSONObject(parser);
        if (parser.nextClean() != 0) throw new HttpError(502);
        return object;
    }

    // Android's JSONTokener accepts comments and recursively descends without a depth limit.
    // Provider replies are shallow objects. Bound nesting before handing data to the parser.
    static void validateEnvelope(String body) throws HttpError {
        if (!body.trim().startsWith("{")) throw new HttpError(502);
        boolean quoted = false, escaped = false;
        int depth = 0;
        for (int i = 0; i < body.length(); i++) {
            char ch = body.charAt(i);
            if (ch < 32 && (quoted || (ch != '\n' && ch != '\r' && ch != '\t'))) throw new HttpError(502);
            if (quoted) {
                if (escaped) escaped = false;
                else if (ch == '\\') escaped = true;
                else if (ch == '"') quoted = false;
            } else if (ch == '"') quoted = true;
            else if (ch == '{' || ch == '[') {
                if (++depth > 32) throw new HttpError(502);
            } else if (ch == '}' || ch == ']') {
                if (--depth < 0) throw new HttpError(502);
            } else if (ch == '/' || ch == '#' || ch == '\'' || ch == ';' || ch == '=')
                throw new HttpError(502);
        }
        if (quoted || depth != 0) throw new HttpError(502);
    }
}

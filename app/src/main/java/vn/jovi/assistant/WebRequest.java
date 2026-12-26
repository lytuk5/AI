package vn.jovi.assistant;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStreamReader;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

/** One cancellable lookup, with a shared deadline across geocoding and forecasts. */
final class WebRequest {
    static final class HttpError extends IOException {
        final int status;
        HttpError(int status) { this.status = status; }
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

    private int remaining() throws InterruptedException, SocketTimeoutException {
        if (cancelled || Thread.currentThread().isInterrupted()) throw new InterruptedException();
        int ms = (int) ((deadline - System.nanoTime()) / 1_000_000L);
        if (ms < 1) throw new SocketTimeoutException();
        return ms;
    }

    JSONObject json(String url, byte[] payload) throws Exception {
        boolean post = payload != null;
        if (deadline == 0) deadline = System.nanoTime() + (post ? 30L : 16L) * 1_000_000_000L;
        remaining();
        HttpsURLConnection connection = (HttpsURLConnection) new URL(url).openConnection();
        active = connection;
        try {
            connection.setRequestMethod(post ? "POST" : "GET");
            connection.setInstanceFollowRedirects(false);
            connection.setUseCaches(false);
            connection.setConnectTimeout(Math.min(6000, remaining()));
            connection.setReadTimeout(Math.min(post ? 25000 : 8000, remaining()));
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "JoviAssistant/1.6 (Android; vn.jovi.assistant)");
            if (post) {
                connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
                connection.setDoOutput(true);
                connection.setFixedLengthStreamingMode(payload.length);
                try (var output = connection.getOutputStream()) {
                    remaining();
                    output.write(payload);
                }
            }
            remaining();
            int code = connection.getResponseCode();
            if (code != 200) throw new HttpError(code);
            try (var reader = new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8)) {
                var json = new StringBuilder();
                char[] buffer = new char[1024];
                for (int count; (count = reader.read(buffer)) != -1; ) {
                    remaining();
                    if (json.length() + count > 65536) throw new HttpError(502);
                    json.append(buffer, 0, count);
                }
                return new JSONObject(json.toString());
            }
        } finally {
            active = null;
            connection.disconnect();
        }
    }
}

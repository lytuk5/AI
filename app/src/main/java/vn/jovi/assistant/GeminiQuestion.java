package vn.jovi.assistant;

import android.content.Context;
import android.os.Handler;

import org.json.JSONObject;

import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import javax.net.ssl.HttpsURLConnection;

final class GeminiQuestion {
    private static final Pattern QUESTION = Pattern.compile(
            "^(?:ai|gì|sao|tại sao|vì sao|thế nào|như thế nào|khi nào|bao giờ|bao nhiêu|ở đâu"
                    + "|cái gì|điều gì|làm sao|làm thế nào|liệu|giải thích|cho (?:tôi|mình) biết"
                    + "|who|what|why|how|when|where|which|is|are|was|were|does|do|did|can|could|would|should"
                    + "|explain|tell me)(?= |$).+"
                    + "|.+ (?:là gì|là ai|ở đâu|thế nào|như thế nào|bao nhiêu|khi nào|ngày mấy|mấy giờ|phải không)$"
                    + "|(?:.* )?có .+ không$");
    private static final Pattern ACTION = Pattern.compile(
            "^(?:mở|vào|bấm|nhấn|chạm|nhập|gõ|đọc|cuộn|gọi|gửi|trả lời|đặt|hẹn|dừng"
                    + "|open|click|tap|type|enter|read|scroll|call|send|reply|set|stop)(?= |$)");

    static boolean isQuestion(String phrase) {
        String command = CommandParser.command(phrase);
        return !command.isEmpty() && !ACTION.matcher(command).find()
                && (CommandParser.stripWakeWord(phrase).endsWith("?") || QUESTION.matcher(command).matches());
    }

    static FutureTask<Void> ask(Context context, Handler handler, String prompt, Consumer<String> result) {
        FutureTask<Void> task = new FutureTask<>(() -> {
            String answer;
            try {
                answer = BuildConfig.AI_ENDPOINT.isEmpty()
                        ? context.getString(R.string.ai_unavailable) : request(context, prompt);
            } catch (Exception error) {
                answer = context.getString(R.string.ai_failed);
            }
            if (!Thread.currentThread().isInterrupted()) {
                String response = answer;
                handler.post(() -> result.accept(response));
            }
            return null;
        });
        new Thread(task, "Jovi online answer").start();
        return task;
    }

    private static String request(Context context, String prompt) throws Exception {
        if (prompt.length() > 1000) return context.getString(R.string.ai_question_too_long);
        byte[] body = new JSONObject().put("question", prompt).toString().getBytes(StandardCharsets.UTF_8);
        HttpsURLConnection connection = (HttpsURLConnection) new URL(BuildConfig.AI_ENDPOINT).openConnection();
        try {
            connection.setRequestMethod("POST");
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(25000);
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(body.length);
            try (var output = connection.getOutputStream()) {
                output.write(body);
            }
            int status = connection.getResponseCode();
            if (status == 429) return context.getString(R.string.ai_limited);
            if (status == 503) return context.getString(R.string.ai_unavailable);
            if (status != 200) return context.getString(R.string.ai_failed);
            try (var reader = new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8)) {
                var json = new StringBuilder();
                char[] buffer = new char[1024];
                for (int count; (count = reader.read(buffer)) != -1; ) {
                    if (json.length() + count > 8192 || Thread.currentThread().isInterrupted()) {
                        return context.getString(R.string.ai_failed);
                    }
                    json.append(buffer, 0, count);
                }
                String answer = new JSONObject(json.toString()).optString("answer").trim();
                return answer.isEmpty() ? context.getString(R.string.ai_no_answer) : answer;
            }
        } finally {
            connection.disconnect();
        }
    }
}

package vn.jovi.assistant;

import android.content.Context;
import android.os.Handler;

import org.json.JSONObject;

import java.io.IOException;
import java.net.URI;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;

final class GeminiQuestion {
    static boolean isQuestion(String phrase) {
        return switch (QuestionRoute.classify(phrase)) {
            case NONE, PRIVATE -> false;
            default -> true;
        };
    }

    static boolean usesNetwork(String prompt) {
        return QuestionRoute.classify(prompt) == QuestionRoute.ONLINE;
    }

    static String networkLabel() {
        return BuildConfig.AI_ENDPOINT.isEmpty() ? "Wikipedia, Open-Meteo"
                : URI.create(BuildConfig.AI_ENDPOINT).getHost() + " (Gemini)";
    }

    static String spokenAnswer(String answer) {
        return answer.split("\\n(?:Nguồn|Sources?)\\s*[:：]", 2)[0].replaceAll("https?://\\S+", "").trim();
    }

    private static String answer(Context context, String prompt, WebRequest request) throws Exception {
        var locale = context.getResources().getConfiguration().getLocales().get(0);
        return switch (QuestionRoute.classify(prompt)) {
            case TIME -> context.getString(R.string.local_time,
                    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(LocalDateTime.now()));
            case DATE -> DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(LocalDateTime.now());
            case INTRO -> context.getString(R.string.local_intro);
            case HELP -> context.getString(R.string.local_help);
            case PRIVATE, NONE -> context.getString(R.string.local_not_sent);
            case TOO_LONG -> context.getString(R.string.ai_question_too_long);
            case ONLINE -> {
                String text = CommandParser.stripWakeWord(prompt);
                if (SensitiveData.privateQuery(text)) yield context.getString(R.string.local_not_sent);
                if (!QuestionSettings.onlineEnabled(context)) yield context.getString(R.string.online_disabled);
                if (!BuildConfig.AI_ENDPOINT.isEmpty()) {
                    byte[] body = new JSONObject().put("question", text).toString().getBytes(StandardCharsets.UTF_8);
                    String reply = WebAnswers.grounded(request.json(BuildConfig.AI_ENDPOINT, body),
                            locale.getLanguage().equals("vi"));
                    yield reply == null ? context.getString(R.string.ai_no_answer) : reply;
                }
                yield WebAnswers.lookup(context, request, text, locale);
            }
        };
    }

    static FutureTask<Void> ask(Context context, Handler handler, String prompt, Consumer<String> result) {
        var request = new WebRequest();
        FutureTask<Void> task = new FutureTask<>(() -> {
            String answer;
            try {
                answer = answer(context, prompt, request);
            } catch (WebRequest.HttpError error) {
                answer = context.getString(errorForStatus(error.status));
            } catch (SocketTimeoutException error) {
                answer = context.getString(R.string.ai_timeout);
            } catch (IOException error) {
                answer = context.getString(R.string.ai_connection_error);
            } catch (Exception error) {
                answer = context.getString(R.string.ai_failed);
            }
            if (!request.cancelled) {
                String response = answer;
                handler.post(() -> {
                    if (!request.cancelled) result.accept(response);
                });
            }
            return null;
        }) {
            @Override public boolean cancel(boolean mayInterruptIfRunning) {
                // The worker may already be done while its callback is still waiting on the UI thread.
                request.cancel();
                return super.cancel(mayInterruptIfRunning);
            }
        };
        new Thread(task, "Jovi answer").start();
        return task;
    }

    static int errorForStatus(int status) {
        return switch (status) {
            case 200 -> 0;
            case 408, 504 -> R.string.ai_timeout;
            case 413 -> R.string.ai_question_too_long;
            case 429 -> R.string.ai_limited;
            case 503 -> R.string.ai_unavailable;
            default -> R.string.ai_failed;
        };
    }

}

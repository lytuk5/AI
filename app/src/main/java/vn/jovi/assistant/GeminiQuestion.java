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
                : URI.create(BuildConfig.AI_ENDPOINT).getHost() + " (Google Gemini, Google Search)";
    }

    static String spokenAnswer(String answer) {
        return answer.split("\\n(?:Nguồn|Sources?)\\s*[:：]", 2)[0].replaceAll("https?://\\S+", "").trim();
    }

    static String localCalendar(Context context, QuestionRoute route) {
        var locale = context.getResources().getConfiguration().getLocales().get(0);
        return switch (route) {
            case TIME -> context.getString(R.string.local_time,
                    DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(LocalDateTime.now()));
            case DATE -> DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale).format(LocalDateTime.now());
            default -> throw new IllegalArgumentException();
        };
    }

    private static QuestionResult answer(Context context, String prompt, WebRequest request) throws Exception {
        var locale = context.getResources().getConfiguration().getLocales().get(0);
        var route = QuestionRoute.classify(prompt);
        return switch (route) {
            case TIME, DATE -> QuestionResult.message(localCalendar(context, route));
            case INTRO -> QuestionResult.message(AssistantProfile.intro(context));
            case HELP -> QuestionResult.message(context.getString(R.string.local_help));
            case PRIVATE, NONE -> QuestionResult.message(context.getString(R.string.local_not_sent));
            case TOO_LONG -> QuestionResult.message(context.getString(R.string.ai_question_too_long));
            case ONLINE -> {
                String text = CommandParser.stripWakeWord(prompt);
                if (SensitiveData.privateQuery(text)) yield QuestionResult.message(context.getString(R.string.local_not_sent));
                if (!QuestionSettings.onlineEnabled(context)) yield QuestionResult.message(context.getString(R.string.online_disabled));
                if (!BuildConfig.AI_ENDPOINT.isEmpty()) {
                    if (IntentSuggestion.endpoint(BuildConfig.AI_ENDPOINT).isEmpty())
                        yield QuestionResult.message(context.getString(R.string.ai_unavailable));
                    byte[] body = new JSONObject().put("question", text).toString().getBytes(StandardCharsets.UTF_8);
                    JSONObject json = request.json(BuildConfig.AI_ENDPOINT, body);
                    if (WebAnswers.requiresSuggestions(json)) {
                        yield QuestionResult.message(context.getString(R.string.ai_search_display_unavailable));
                    }
                    String reply = WebAnswers.grounded(json, locale.getLanguage().equals("vi"));
                    // Keep Gemini results transient. Search metadata must stay with its original result.
                    yield QuestionResult.message(reply == null ? context.getString(R.string.ai_no_answer) : reply);
                }
                yield WebAnswers.lookup(context, request, text, locale);
            }
        };
    }

    static FutureTask<Void> ask(Context context, Handler handler, String prompt, Consumer<QuestionResult> result) {
        var request = WebRequest.forLookup(context);
        boolean online = usesNetwork(prompt);
        return request.start("Jovi answer", () -> {
            QuestionResult answer;
            try {
                answer = answer(context, prompt, request);
            } catch (WebRequest.AccessChanged revoked) {
                answer = QuestionResult.message(context.getString(R.string.online_disabled));
            } catch (WebRequest.HttpError error) {
                answer = QuestionResult.message(context.getString(errorForStatus(error.status)));
            } catch (SocketTimeoutException error) {
                answer = QuestionResult.message(context.getString(R.string.ai_timeout));
            } catch (IOException error) {
                answer = QuestionResult.message(context.getString(R.string.ai_connection_error));
            } catch (Exception error) {
                answer = QuestionResult.message(context.getString(R.string.ai_failed));
            }
            if (!request.cancelled) {
                QuestionResult response = answer;
                handler.post(() -> {
                    if (request.cancelled) return;
                    if (online && !request.permitted()) {
                        result.accept(QuestionResult.message(context.getString(R.string.online_disabled)));
                    } else result.accept(response);
                });
            }
            return null;
        });
    }

    static int errorForStatus(int status) {
        return switch (status) {
            case 200 -> 0;
            case 400, 422 -> R.string.ai_invalid_question;
            case 401, 403 -> R.string.ai_access_denied;
            case 408, 504 -> R.string.ai_timeout;
            case 413 -> R.string.ai_question_too_long;
            case 429 -> R.string.ai_limited;
            case 404, 502, 503 -> R.string.ai_unavailable;
            default -> R.string.ai_failed;
        };
    }

}

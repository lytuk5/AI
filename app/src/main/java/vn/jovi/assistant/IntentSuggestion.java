package vn.jovi.assistant;

import android.content.Context;
import org.json.JSONObject;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Explicit one-shot text classification. Remote text is never executed or displayed. */
final class IntentSuggestion {
    private static final Pattern LOCAL_ONLY = Pattern.compile(
            "\\b(?:goi|nhan|gui|tra loi|danh ba|tin nhan|doc|nhap|bam|cham|man hinh|tai khoan|ngan hang"
            + "|mat khau|ma pin|vi tri|lien he|thong bao|ho ten|zalo|messenger|whatsapp|dia chi|nhip tim|suc khoe|lich hen|ghi chu|call|sms|text|send|contacts?"
            + "|so tay|viec hom nay|tai lieu|phan tich anh|kich ban|tu dong hoa|nhac toi|nhac minh"
            + "|note|notes|notebook|planner|tasks?|document|image|automation|reminder|reply|screen|dial|location|notification|email|my name|health|bank|type|click|messages?|address|password|account|token|login)\\b");

    static boolean allowed(String text) {
        if (text == null || text.trim().isEmpty() || text.length() > 240 || SensitiveData.privateQuery(text)
                || !text.matches("[\\p{L}\\p{M} .,!?'’-]+")) return false;
        if (PersonalMemory.parse(text) != null || NaturalPhrases.suggestion(text) != null
                || Recall.query(text) != null) return false;
        String phrase = CommandParser.command(text);
        String folded = CommandParser.foldAccents(phrase);
        if (ShortDialogue.incomplete(folded) || folded.matches(".*\\b(?:khong muon|dung co|thoi bo|do not|never|don['’]t|hoac|or)\\b.*"))
            return false;
        return !phrase.isEmpty() && !CommandSession.negated(phrase) && !CommandParser.isCancel(phrase)
                && !LOCAL_ONLY.matcher(CommandParser.foldAccents(phrase)).find();
    }

    static String endpoint(String configured) {
        if (configured == null || !configured.endsWith("/v1/question")) return "";
        try {
            URI url = URI.create(configured);
            if (!"https".equals(url.getScheme()) || url.getHost() == null || url.getUserInfo() != null
                    || url.getQuery() != null || url.getFragment() != null
                    || url.getPort() == 0 || url.getPort() > 65535
                    || !url.getRawPath().matches("/(?:[a-zA-Z0-9_-]+/)*v1/question")
                    || url.getHost().endsWith(".") || url.getHost().toLowerCase(java.util.Locale.ROOT).endsWith("googleapis.com")
                    || configured.contains("AIza")) return "";
            return url.resolve("intent").toASCIIString();
        } catch (IllegalArgumentException invalid) {
            return "";
        }
    }

    static String command(String label, boolean vi) {
        if (label == null) return null;
        return switch (label) {
            case "BATTERY" -> vi ? "Pin còn bao nhiêu?" : "Battery level";
            case "VOLUME" -> vi ? "Âm lượng hiện tại" : "Media volume";
            case "TIME" -> vi ? "Mấy giờ rồi?" : "What time is it?";
            case "DATE" -> vi ? "Hôm nay là thứ mấy?" : "What day is it?";
            case "HELP" -> vi ? "Trợ giúp" : "Help";
            case "MUSIC_CHILL" -> vi ? "Tìm video nhạc chill trên YouTube" : "Find chill music on YouTube";
            case "MUSIC_FOCUS" -> vi ? "Tìm video nhạc tập trung trên YouTube" : "Find focus music on YouTube";
            default -> null;
        };
    }

    static FutureTask<Void> fetch(Context c, String text, boolean vi, Consumer<String> callback) {
        WebRequest request = WebRequest.forLookup(c);
        return request.start("Jovi suggestion", () -> {
            String proposed = null;
            try {
                String url = endpoint(BuildConfig.AI_ENDPOINT);
                if (!url.isEmpty() && allowed(text) && request.permitted()) {
                    byte[] payload = new JSONObject().put("text", text).toString().getBytes(StandardCharsets.UTF_8);
                    JSONObject json = request.json(url, payload);
                    if (json.length() == 1 && json.opt("intent") instanceof String label)
                        proposed = command(label, vi);
                }
            } catch (Exception unavailable) {
                // Keep the original phrase private on errors. Do not retry with a search service.
            }
            String result = proposed;
            c.getMainExecutor().execute(() -> {
                if (!request.cancelled) callback.accept(request.permitted() ? result : null);
            });
            return null;
        });
    }
}

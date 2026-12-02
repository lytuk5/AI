package vn.jovi.assistant;

import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;

import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class YouTubeSearch {
    static final String PACKAGE = "com.google.android.youtube";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern REQUEST = Pattern.compile(
            "^(?:jovi[\\s,]+)?(?:tìm(?: kiếm)?(?: bài hát| video| bài nhạc)?|(?:find|search(?: for)?)(?: (?:the )?(?:song|video))?)(?:\\s+(.+?))?[.!?]*$", FLAGS);
    private static final Pattern PLATFORM = Pattern.compile("(?:^|\\s+)(?:trên|ở|on) youtube$", FLAGS);
    private static final Pattern OPEN_THEN_SEARCH = Pattern.compile(
            "^(?:mở youtube(?:,| rồi| và)|open youtube(?:,| then| and))\\s+", FLAGS);
    private static final Pattern SEARCH_AND_PLAY = Pattern.compile(
            "^(?:mở youtube(?:,| rồi| và) +)?tìm(?: kiếm)?(?: nhạc| video| bài hát)? +(.+?)(?: trên youtube)?(?:,| rồi| và) +(phát (?:kết quả|video) .+)$", FLAGS);

    record SearchAndPlay(String query, int result) {}

    static SearchAndPlay searchAndPlay(String phrase) {
        var match = SEARCH_AND_PLAY.matcher(CommandParser.command(phrase));
        if (!match.matches()) return null;
        int result = YouTubeControls.resultNumber(match.group(2));
        return result == 0 ? null : new SearchAndPlay(match.group(1), result);
    }

    static boolean needsQuery(String phrase) {
        return switch (CommandParser.command(phrase)) {
            case "tìm trên youtube", "tìm video trên youtube", "tìm kiếm trên youtube",
                 "mở youtube rồi tìm", "search youtube", "search on youtube", "open youtube then search" -> true;
            default -> false;
        };
    }

    static boolean handle(Context context, String phrase, boolean inYouTube, Consumer<String> feedback) {
        var command = CommandParser.stripWakeWord(phrase);
        var open = OPEN_THEN_SEARCH.matcher(command);
        boolean explicitYouTube = open.find();
        Matcher request = REQUEST.matcher(explicitYouTube ? command.substring(open.end()) : command);
        if (!request.matches()) return false;

        String query = request.group(1);
        if (query != null) query = query.trim();
        if (!inYouTube && !explicitYouTube && (query == null || !PLATFORM.matcher(query).find())) return false;

        if (!AppAccess.allows(context, "YouTube")) {
            feedback.accept(context.getString(R.string.access_required));
            return true;
        }
        if (!AppPolicy.canLaunch(context, PACKAGE)) {
            feedback.accept(context.getString(R.string.app_policy_blocked));
            return true;
        }
        if (query != null) query = PLATFORM.matcher(query).replaceFirst("").trim();
        if (query == null || query.isEmpty()) {
            feedback.accept(context.getString(R.string.search_prompt));
            return true;
        }

        launch(context, query, feedback);
        return true;
    }

    static boolean launch(Context context, String query, Consumer<String> feedback) {
        if (!AppAccess.allows(context, "YouTube") || !AppPolicy.canLaunch(context, PACKAGE)) {
            feedback.accept(context.getString(R.string.access_required));
            return false;
        }
        Intent search = new Intent(Intent.ACTION_SEARCH)
                .setPackage(PACKAGE)
                .putExtra(SearchManager.QUERY, query)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(search);
        } catch (ActivityNotFoundException | SecurityException error) {
            feedback.accept(context.getString(R.string.search_failed));
            return false;
        }
        return true;
    }
}

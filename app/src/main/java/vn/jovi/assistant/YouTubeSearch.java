package vn.jovi.assistant;

import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;

import java.util.function.Consumer;
import java.util.regex.Pattern;

final class YouTubeSearch {
    static final String PACKAGE = "com.google.android.youtube";
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String SITE = "(?:youtube|you tube|iu túp|iu tup)";
    private static final String CONNECT = "(?:, *(?:(?:rồi|roi|và|va|then|and) )?| (?:rồi|roi|và|va|then|and) +| +)";
    private static final Pattern REQUEST = Pattern.compile(
            "^(?:tìm(?: kiếm)?|tim(?: kiem)?|find|search(?: for)?)"
                    + "(?: (?:the )?(?:bài hát|bai hat|video|bài nhạc|bai nhac|nhạc|nhac|song))?(?: +(.+?))?[.!?]*$", FLAGS);
    private static final Pattern PLATFORM = Pattern.compile("(?:^| +)(?:trên|tren|ở|on) " + SITE + "[.!?]*$", FLAGS);
    private static final Pattern OPEN = Pattern.compile("^(?:mở|mo|open) " + SITE + CONNECT, FLAGS);
    private static final Pattern SELECT = Pattern.compile(
            "(?:, *(?:(?:rồi|roi|và|va|then|and) )?| (?:rồi|roi|và|va|then|and) +)"
                    + "((?:phát|phat|mở|mo|play|open) .+)$", FLAGS);
    private static final Pattern EMPTY = Pattern.compile(
            "(?:search youtube|search on youtube|open youtube then search|"
                    + "(?:mo you ?tube(?:,| roi| va)? )?tim(?: kiem)?(?: video| nhac| bai hat)?(?: tren you ?tube)?)");

    record SearchAndPlay(String query, int result) {}
    record Search(String query, boolean explicit, boolean hasSelection, int result) {}

    private static Search parse(String phrase) {
        String original = CommandParser.stripWakeWord(phrase);
        if (original.isEmpty() || original.length() > 500) return null;
        var open = OPEN.matcher(original);
        boolean explicit = open.find();
        var request = REQUEST.matcher(explicit ? original.substring(open.end()) : original);
        if (!request.matches()) return null;
        String query = request.group(1) == null ? "" : request.group(1).trim();
        var play = SELECT.matcher(query);
        boolean selection = play.find();
        int index = 0;
        if (selection) {
            index = YouTubeControls.resultNumber(CommandParser.command(play.group(1)));
            query = query.substring(0, play.start()).trim();
        }
        var platform = PLATFORM.matcher(query);
        if (platform.find()) {
            explicit = true;
            query = query.substring(0, platform.start()).trim();
        }
        return new Search(query, explicit, selection, index);
    }

    static boolean recognizes(String phrase) { return parse(phrase) != null; }

    static boolean unsafe(String phrase) {
        Search s = parse(phrase);
        return s != null && !s.query().isEmpty() && SensitiveData.privateQuery(s.query());
    }

    static boolean malformedSequence(String phrase) {
        Search s = parse(phrase);
        return s != null && s.hasSelection() && (s.result() == 0 || s.query().isEmpty());
    }

    static SearchAndPlay searchAndPlay(String phrase) {
        Search s = parse(phrase);
        if (s == null || !s.hasSelection() || s.result() < 1 || s.query().isEmpty()
                || SensitiveData.privateQuery(s.query())) return null;
        return new SearchAndPlay(s.query(), s.result());
    }

    static boolean needsQuery(String phrase) {
        String cmd = CommandParser.foldAccents(CommandParser.command(phrase));
        if (cmd.equals("tim") || cmd.equals("tim kiem")) return false;
        return EMPTY.matcher(cmd).matches();
    }

    static boolean handle(Context context, String phrase, boolean inYouTube, Consumer<String> feedback) {
        Search s = parse(phrase);
        if (s == null) return false;
        if (s.hasSelection()) {
            feedback.accept(context.getString(R.string.action_youtube_help));
        } else if (s.query().isEmpty()) {
            feedback.accept(context.getString(R.string.search_prompt));
        } else if (!s.explicit() && !inYouTube) {
            feedback.accept(context.getString(R.string.action_unknown));
        } else if (launch(context, s.query(), feedback)) {
            feedback.accept(context.getString(R.string.action_youtube_sent));
        }
        return true;
    }

    static boolean launch(Context context, String query, Consumer<String> feedback) {
        if (SensitiveData.privateQuery(query)) {
            feedback.accept(context.getString(R.string.action_private_query));
            return false;
        }
        if (!WakeService.canHearCommand(context) || !AppPolicy.canLaunch(context, PACKAGE)) {
            feedback.accept(context.getString(R.string.app_policy_blocked));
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

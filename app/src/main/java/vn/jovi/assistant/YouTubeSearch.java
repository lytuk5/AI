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
    private static final String SITE = "(?:you ?tube|(?:iu|diu|du|giu) t[úu]p)";
    private static final String THEN = "(?:(?:rồi |roi )?sau (?:đó|do)|rồi|roi|và|va|and then|then|and)";
    private static final String CONNECT = "(?:, *(?:" + THEN + " )?| " + THEN + " +| +)";
    private static final Pattern SITE_FIRST = Pattern.compile(
            "^(?:(?:tìm(?: kiếm)?|tim(?: kiem)?) (?:trên|tren|ở) " + SITE
                    + "|search (?:on )?" + SITE + "(?: for)?)(?: +(.+?))?[.!?]*$", FLAGS);
    // Do not send a trailing action, rejection or confirmation as part of a public search.
    private static final Pattern EXTRA_ACTION = Pattern.compile(
            "(?:[,;] *| (?:roi|sau do|va|xong|tiep theo|and|then|after that) +)"
                    + "(?:dung|khong (?:can|mo|tim|gui|goi)|huy|thoi|xac nhan|dong y|mo|bat|tat|gui|goi|nhan"
                    + "|tra loi|doc|bam|cham|chuyen tien|doi|chinh|giam|tang|dat|hen|chon|phat|tim kiem"
                    + "|cancel|stop|do not|don['’]t|confirm|send|call|text|reply|read|play|choose|open|start|search)\\b"
                    + "|^(?:nhan tin|goi cho|gui cho|gui tin|send a message|call my)\\b");
    // A foreign app destination must not be forwarded to YouTube, even when a result
    // number follows or YouTube is already on screen. Plain video titles may name an app.
    private static final Pattern OTHER_SITE = Pattern.compile(
            "\\b(?:tren|o|on|in|via) (?:ung dung |app )?(?:za ?lo|gia lo|messenger|me sen gio|"
                    + "tik ?tok|tich toc|face ?book|whatsapp|telegram|instagram|google(?: maps)?|spotify)\\b");
    private static final Pattern HIDDEN = Pattern.compile("[\\p{Cf}\\p{Cc}\\p{Zl}\\p{Zp}]");
    private static final Pattern REQUEST = Pattern.compile(
            "^(?:tìm(?: kiếm)?|tim(?: kiem)?|find|search(?: for)?)"
                    + "(?: (?:the )?(?:bài hát|bai hat|video|bài nhạc|bai nhac|song))?(?: +(.+?))?[.!?]*$", FLAGS);
    private static final Pattern PLATFORM = Pattern.compile("(?:^| +)(?:trên|tren|ở|on) " + SITE + "[.!?]*$", FLAGS);
    private static final Pattern OPEN = Pattern.compile("^(?:mở|mo|open) " + SITE + CONNECT, FLAGS);
    private static final Pattern SELECT = Pattern.compile(
            "(?:, *(?:" + THEN + " )?| " + THEN + " +)"
                    + "((?:phát|phat|mở|mo|chọn|chon|bật|bat|play|open|choose) .+)$", FLAGS);
    private static final Pattern NEW_COMMAND = Pattern.compile(
            "^(?:mo|vao|bat|tat|goi|nhan|gui|tra loi|doc|bam|dat|hen|chinh|tang|giam|dung|hay|khong|huy"
            + "|phat|chon|tim|open|call|text|reply|send|read|set|play|choose|stop|cancel|search|find)\\b"
            + "|\\b(?:roi|sau do|tiep theo|then)\\b");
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
        var request = SITE_FIRST.matcher(original);
        if (request.matches()) {
            explicit = true;
        } else {
            request = REQUEST.matcher(explicit ? original.substring(open.end()) : original);
            if (!request.matches()) return null;
        }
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
        return s != null && (SensitiveData.privateQuery(phrase)
                || !s.query().isEmpty() && SensitiveData.privateQuery(s.query()));
    }

    private static boolean compound(String query) {
        String command = CommandParser.command(query);
        String folded = CommandParser.foldAccents(command);
        return CommandParser.isCancel(command) || CommandSession.orphanConfirmation(command)
                || CommandSession.negated(command) || EXTRA_ACTION.matcher(folded).find()
                || OTHER_SITE.matcher(folded).find() || HIDDEN.matcher(query).find();
    }

    static boolean malformedSequence(String phrase) {
        Search s = parse(phrase);
        return s != null && (compound(s.query()) || s.hasSelection() && (s.result() == 0 || s.query().isEmpty()));
    }

    static SearchAndPlay searchAndPlay(String phrase) {
        Search s = parse(phrase);
        if (s == null || !s.hasSelection() || s.result() < 1 || s.query().isEmpty() || compound(s.query())
                || SensitiveData.privateQuery(phrase) || SensitiveData.privateQuery(s.query())) return null;
        return new SearchAndPlay(s.query(), s.result());
    }

    static boolean needsQuery(String phrase) {
        String cmd = CommandParser.foldAccents(CommandParser.command(phrase));
        if (cmd.equals("tim") || cmd.equals("tim kiem")) return false;
        if (EMPTY.matcher(cmd).matches()) return true;
        Search request = parse(phrase);
        return request != null && request.explicit() && request.query().isEmpty() && !request.hasSelection();
    }

    // A reply to “What should I search for?” supplies only a search term. A change of
    // subject, an approval or a second action must never become a YouTube request.
    static String completeQuery(String answer) {
        if (answer == null || answer.length() > CommandSession.MAX_REQUEST || SensitiveData.privateQuery(answer))
            return null;
        String command = CommandParser.command(answer);
        String folded = CommandParser.foldAccents(command);
        if (command.isEmpty() || CommandParser.isCancel(command) || CommandSession.negated(command)
                || CommandSession.orphanConfirmation(command) || ShortDialogue.incomplete(folded)
                || NEW_COMMAND.matcher(folded).find() || ShortDialogue.topicOf(NaturalPhrases.rewrite(answer)) != null)
            return null;
        String query = "tìm video " + CommandParser.stripWakeWord(answer) + " trên YouTube";
        var search = parse(query);
        return search == null || search.hasSelection() || search.query().isEmpty() || !search.explicit()
                || compound(search.query()) || SensitiveData.privateQuery(search.query()) ? null : query;
    }

    static boolean handle(Context context, String phrase, boolean inYouTube, Consumer<String> feedback) {
        Search s = parse(phrase);
        if (s == null) return false;
        if (unsafe(phrase)) {
            feedback.accept(context.getString(R.string.action_private_query));
        } else if (compound(s.query())) {
            feedback.accept(context.getString(R.string.youtube_actions_separate));
        } else if (s.hasSelection()) {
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
        if (query == null || query.trim().isEmpty() || query.length() > CommandSession.MAX_REQUEST || compound(query)) {
            feedback.accept(context.getString(R.string.youtube_actions_separate));
            return false;
        }
        if (SensitiveData.privateQuery(query)) {
            feedback.accept(context.getString(R.string.action_private_query));
            return false;
        }
        if (!WakeService.canHearCommand(context)) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return false;
        }
        if (!AppPolicy.canLaunch(context, PACKAGE)) {
            feedback.accept(context.getString(R.string.action_youtube_unavailable));
            return false;
        }
        Intent search = new Intent(Intent.ACTION_SEARCH)
                .setPackage(PACKAGE)
                .putExtra(SearchManager.QUERY, query)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            var resolved = context.getPackageManager().resolveActivity(search,
                    android.content.pm.PackageManager.MATCH_DEFAULT_ONLY);
            var info = resolved == null ? null : resolved.activityInfo;
            if (info == null || !info.enabled || !info.exported || !PACKAGE.equals(info.packageName)) {
                feedback.accept(context.getString(R.string.search_failed));
                return false;
            }
            if (!WakeService.canHearCommand(context)) {
                feedback.accept(context.getString(R.string.wake_unlock));
                return false;
            }
            if (!AppPolicy.canLaunch(context, PACKAGE)) {
                feedback.accept(context.getString(R.string.app_policy_blocked));
                return false;
            }
            context.startActivity(search.setClassName(PACKAGE, info.name));
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException | IllegalStateException error) {
            feedback.accept(context.getString(R.string.search_failed));
            return false;
        }
        return true;
    }
}

package vn.jovi.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;

import java.util.Collections;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * A single wake utterance may propose one known launcher entry. Never forward
 * buffered speech to the normal command, correction, search or dictation paths.
 */
final class WakeLaunch {
    private static final String HELP = "(?:giúp|giùm|dùm|hộ|cho|giup|gium|dum|ho) (?:mình|tôi|tui|minh|toi)";
    private static final Pattern REQUEST = Pattern.compile(
            "(?:(?:hãy|làm ơn|vui lòng|bạn(?: có thể)?|lam on|vui long|ban(?: co the)?|" + HELP + ") )?"
            + "(?:mở|vào|mo|vao) (?:" + HELP + " )?(?:(?:ứng dụng|ung dung|app) )?"
            + "(\\p{L}+(?: \\p{L}+){0,3}?)(?: lên| len)?(?: " + HELP + ")?(?: với| đi| voi| di)?(?: nhé| nha| ạ| nhe)?");

    private WakeLaunch() {}

    // Require an explicit opening verb. A whole, known app name is the only
    // variable part of the request. No package labels or fuzzy name searches.
    private static String proposedName(String text) {
        var request = REQUEST.matcher(WakeQuery.normalize(text));
        if (!request.matches()) return null;
        String label = request.group(1);
        String app = AppNames.alias(label);
        return switch (app) {
            case "Zalo", "YouTube", "Facebook", "Messenger", "WhatsApp", "TikTok", "Google Maps",
                    "Spotify", "Instagram", "Telegram", "ChatGPT" -> app;
            default -> null;
        };
    }

    static String target(String text) {
        String name = proposedName(text);
        return name == null ? null : AppNames.official(name);
    }

    static void review(Context context, CommandSession session, String text,
                       Consumer<String> prompt, Consumer<String> feedback) {
        String canonical = proposedName(text);
        if (canonical == null || !WakeQuery.enabled(context) || session.waiting()
                || ReaderActivity.isReading()) {
            feedback.accept(context.getString(R.string.command_cancelled));
            return;
        }
        session.clear();
        try {
            // Pin both package and launcher component for the separate confirmation.
            // A missing official app must never fall back to a lookalike or a web search.
            var target = AppNames.checkedTarget(context, canonical);
            if (!target.available()) {
                feedback.accept(context.getString(target.problem()));
                return;
            }
            String id = target.packageName();
            var launch = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(id, target.className());
            ResolveInfo entry = context.getPackageManager().resolveActivity(launch, 0);
            if (entry == null || entry.activityInfo == null || !entry.activityInfo.exported
                    || !entry.activityInfo.enabled || !id.equals(entry.activityInfo.packageName)
                    || !target.className().equals(entry.activityInfo.name)) {
                feedback.accept(context.getString(R.string.app_missing));
                return;
            }
            if (!WakeQuery.enabled(context) || ReaderActivity.isReading()) {
                feedback.accept(context.getString(R.string.command_cancelled));
                return;
            }
            // reviewApps requests a fresh, one-use confirmation even for one
            // exact match. openResolved checks unlock and app approval again.
            session.reviewApps(context, Collections.singletonMap(id, entry), prompt, feedback);
        } catch (SecurityException | IllegalArgumentException | IllegalStateException denied) {
            feedback.accept(context.getString(R.string.app_policy_blocked));
        }
    }
}

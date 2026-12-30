package vn.jovi.assistant;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

import java.util.regex.Pattern;

/** Voice only opens the editor. Each run requires a fresh on-screen confirmation. */
final class RoutineCommands {
    private static final Pattern BEDTIME = Pattern.compile(
            "(?:(?:toi|minh|tao|to|tui|em|anh|chi) )?(?:chuan bi |sap )?di ngu(?: roi)?(?: thoi| nhe| nha| day)?"
            + "|(?:(?:mo|bat|chay) )?(?:che do ngu|kich ban di ngu|thoi quen di ngu)"
            + "|(?:start |open )?(?:my )?bedtime(?: routine)?|good night|i(?: am|[’']m) going to bed");

    static boolean handles(String phrase) {
        return phrase != null && BEDTIME.matcher(
                CommandParser.foldAccents(CommandParser.command(phrase))).matches();
    }

    static int open(Context context) {
        if (!WakeService.canHearCommand(context)) return R.string.wake_unlock;
        Intent intent = new Intent(context, RoutineActivity.class);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            return R.string.routine_review_hint;
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            return R.string.routine_unavailable;
        }
    }
}

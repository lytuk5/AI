package vn.jovi.assistant;

import java.util.Collections;
import java.util.regex.Pattern;

/** Interpret self-corrections only on a fresh, complete request from the foreground assistant. */
final class SpokenRevision {
    private SpokenRevision() {}

    private static final Pattern EDIT = Pattern.compile(
            "[, ]+(?:a khong|a hong|ay nham|noi nham|nham roi|i mean|no instead)(?:[, ]+|$)");
    private static final Pattern OPEN = Pattern.compile(
            "(?:mở|mo|vào|vao|open) (?:(?:ứng dụng|ung dung|app) )?([\\p{L}]+(?: [\\p{L}]+){0,3})");
    private static final Pattern DOUBT = Pattern.compile(
            "\\b(?:khong|hong|khoan|huy|thoi(?! tiet\\b)|nham|dung lai|dung mo|hay la|hoac|instead|cancel|stop|not|no|i mean"
                    + "|la gi|nhu the nao|de lam gi|co duoc|duoc ko|duoc chua|duoc chu|co sao|hay khong)\\b");
    private static final CommandSequence STOP = new CommandSequence(Collections.emptyList(), true, 0);

    static boolean unsafeLaunch(String text) {
        String raw = CommandParser.command(text);
        String label = AppCommands.label(raw);
        return CommandSession.Confirmation.questionForm(text) || label.endsWith(" à") || label.endsWith(" hả")
                || DOUBT.matcher(CommandParser.foldAccents(label)).find();
    }

    private static String knownLaunch(String text) {
        var open = OPEN.matcher(text);
        if (!open.matches()) return "";
        String app = AppNames.alias(open.group(1));
        return AppNames.official(app).isEmpty() ? "" : app;
    }

    static CommandSequence parse(String text) {
        if (text == null || text.length() > CommandSession.MAX_REQUEST) return null;
        String raw = CommandParser.command(text);
        String folded = CommandParser.foldAccents(raw);
        if (folded.length() != raw.length()) return null;
        var edit = EDIT.matcher(folded);
        if (!edit.find()) return null;
        String before = raw.substring(0, edit.start());
        if (knownLaunch(before).isEmpty()) return AppCommands.opensApp(before) ? STOP : null;
        if (CommandSession.Confirmation.questionForm(text) || raw.length() > 160 || SensitiveData.privateQuery(text)) return STOP;
        String target = knownLaunch(raw.substring(edit.end()));
        if (target.isEmpty()) return STOP;
        // Reuse sequence review, target pinning, lock check, timeout and one-use confirmation.
        var step = new CommandSequence.Step("open " + target, null, null, target);
        return new CommandSequence(Collections.singletonList(step), false, 0);
    }
}

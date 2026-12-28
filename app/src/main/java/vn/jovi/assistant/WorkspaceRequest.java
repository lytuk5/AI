package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Open an editor or picker. A note is a draft, never a command. */
record WorkspaceRequest(Target target, String draft) {
    enum Target { PLANNER, STUDY, SUMMARY, LISTEN, MESSAGES }
    boolean study() { return target == Target.STUDY; }

    private static final Pattern RECAP = Pattern.compile(
            "(?:(?:hay|vui long|toi muon|minh muon) )?(?:(?:nghe|doc)(?: va| roi)? )?"
            + "(?:tom tat|tom luoc)(?: lai)?(?: giup (?:toi|minh))?(?: noi dung)? "
            + "((?:cuoc |doan |buoi )?(?:tro chuyen|hoi thoai|hop|noi chuyen|chat)|"
            + "(?:cac |doan )?tin nhan(?: moi| gan day)?)"
            + "(?: nay| vua roi)?(?: (?:cho|giup) (?:toi|minh))?(?: nhe| di)?");
    private static final Pattern EN_RECAP = Pattern.compile(
            "(?:please )?(?:summari[sz]e|recap) (?:my |this |the )?(conversation|chat|meeting|messages|notifications)");

    private static WorkspaceRequest recap(String command) {
        var match = RECAP.matcher(command);
        if (!match.matches()) {
            match = EN_RECAP.matcher(command);
            if (!match.matches()) return null;
        }
        String kind = match.group(1);
        if (kind.contains("tin nhan") || kind.equals("messages") || kind.equals("notifications"))
            return new WorkspaceRequest(Target.MESSAGES, "");
        boolean live = command.contains("nghe ") || kind.endsWith("hop") || kind.equals("meeting");
        return new WorkspaceRequest(live ? Target.LISTEN : Target.SUMMARY, "");
    }

    private static final Pattern NOTE = Pattern.compile(
            "(?:ghi chu|them ghi chu|tao ghi chu|note|take a note)(?:[ ,:]+(.+))?",
            Pattern.DOTALL);

    static WorkspaceRequest parse(String phrase) {
        String raw = CommandParser.stripWakeWord(phrase);
        String command = CommandParser.foldAccents(CommandParser.command(raw));
        return switch (command) {
            case "mo so tay", "so tay", "viec hom nay", "xem viec hom nay", "mo ghi chu", "lich hom nay", "tom tat lich hom nay", "daily agenda",
                    "open planner", "open notebook", "today's tasks" -> new WorkspaceRequest(Target.PLANNER, "");
            case "doc tai lieu", "phan tich anh", "mo tai lieu", "read document",
                    "analyze image", "analyse image" -> new WorkspaceRequest(Target.STUDY, "");
            default -> {
                var note = NOTE.matcher(command);
                if (!note.matches()) yield recap(command);
                if (note.group(1) == null) yield new WorkspaceRequest(Target.PLANNER, "");
                int offset = note.start(1);
                // Only the ASCII-folded prefix contributes to the offset.
                if (offset > raw.length() || !CommandParser.foldAccents(
                        raw.substring(0, offset).toLowerCase(java.util.Locale.ROOT))
                        .equals(command.substring(0, offset))) yield null;
                yield new WorkspaceRequest(Target.PLANNER, raw.substring(offset));
            }
        };
    }
}

package vn.jovi.assistant;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class CommandParser {
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern WAKE = Pattern.compile(
            "^(?:(?:jovi|joby|giô vi|giôvi)(?:[\\s,.!?:]+|$)){1,2}",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern END = Pattern.compile("[\\s,.!?:]+$");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    // Whole utterances only. "Dừng đọc", "dừng video" and dictated text have their own handlers.
    private static final Pattern CANCEL = Pattern.compile(
            "(?:thoi[, ]+)?(?:huy(?: bo)?|dung|ngung|bo qua|bo di|thoi|khoi|khong can(?: lam)?(?: nua)?|dung lam nua)"
            + "(?: lai| het| tat ca| lenh(?: nay| vua roi)?| cac lenh(?: con lai)?| thao tac(?: nay)?)?"
            + "(?: di| ngay| nhe| nha| giup (?:toi|minh))?"
            + "|(?:cancel|stop)(?: it| that| now| all| everything| the rest| all commands)?(?: please)?"
            + "|never mind|nevermind");
    private static final Pattern OPEN = Pattern.compile("^(?:mo(?: ung dung)?|vao(?: ung dung)?|open(?: the app)?) (.+)$");

    static String stripWakeWord(String phrase) {
        if (phrase == null) return "";
        String normalized = SPACE.matcher(Normalizer.normalize(phrase, Normalizer.Form.NFC).trim()).replaceAll(" ");
        return WAKE.matcher(normalized.trim()).replaceFirst("");
    }

    static String command(String phrase) {
        return END.matcher(stripWakeWord(phrase)).replaceFirst("").toLowerCase(Locale.ROOT);
    }

    static String foldAccents(String command) {
        return MARKS.matcher(Normalizer.normalize(command, Normalizer.Form.NFD))
                .replaceAll("").replace('đ', 'd');
    }

    static boolean isCancel(String command) {
        if (command == null || command.length() > 60 || command.startsWith("đúng")
                || command.startsWith("dùng") || command.startsWith("thời")) return false;
        return CANCEL.matcher(foldAccents(command)).matches();
    }

    static String appCommand(String phrase) {
        String command = command(phrase);
        var open = OPEN.matcher(foldAccents(command));
        if (!open.matches()) return command;
        return switch (open.group(1).replace(" ", "")) {
            case "tiktok", "tichtoc" -> "open tiktok";
            case "youtube", "iutup", "dutup", "youtup", "iutip", "dutip" -> "open youtube";
            case "zalo", "gialo" -> "open zalo";
            case "mess", "messenger" -> "open messenger";
            case "whatsapp", "oatap" -> "open whatsapp";
            case "tinnhan", "sms", "messages" -> "open messages";
            default -> command;
        };
    }
}

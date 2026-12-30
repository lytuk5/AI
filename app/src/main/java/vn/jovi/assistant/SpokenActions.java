package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Parse only complete, fresh device and clock requests. Never clean up dictated text or approvals. */
final class SpokenActions {
    private SpokenActions() {}

    static final String ME = "(?:toi|minh|tao|to|tui|em|anh|chi|tau|con)";
    static final String HELP = "(?:cho|giup|ho|dum|gium) " + ME;
    static final String PREFIX = "(?:oi[, ]+)?(?:(?:ban|cau)(?: oi)?[, ]+)?"
            + "(?:(?:hay|vui long|lam on|co the|" + ME + " muon|" + HELP + ")[, ]+)?";
    // Standalone "a" and "nho" can also be part of app names like Camera A or Máy tính nhỏ.
    static final String SUFFIX = "(?:,? " + HELP + ")?(?:,? (?:di|voi|duoc khong|duoc hong)(?: a)?)?"
            + "(?:,? (?:nha|nhe|hen|nghen|nghe nhe|nha hen))?";
    private static final Pattern ACTION = Pattern.compile(PREFIX
            + "(dat(?: hen gio| bao thuc)?|hen gio|hen bao thuc|bao thuc|dem nguoc|danh thuc " + ME
            + "|bat|tat|mo|vao|tang|giam|ha|van|chinh|de|kiem tra|xem|tam dung|tiep tuc|chuyen|nho|to|lon|cho|lam)"
            + "(?: " + HELP + ")? (.+?)" + SUFFIX + "(?:,? (?:a|nho))?");
    private static final Pattern TORCH = Pattern.compile("(?:cai )?(?:den (?:pin|flash)|flash)(?: len)?");
    private static final String SOUND = "(?:tieng(?: nhac| loa| video)?|am luong(?: nhac)?|nhac|am thanh)";
    private static final String SCREEN = "man hinh(?: may| dien thoai)?";
    private static final String SMALL_STEP = "(?: (?:mot |1 )?(?:xiu|chut|ti|it|nac|teo|chut xiu|ti xiu|chut xi|ti ti))?";
    private static final Pattern VOLUME_UP = Pattern.compile(
            "(?:tang " + SOUND + "(?: len)?|(?:van|chinh) (?:to|lon) " + SOUND + "(?: len)?"
            + "|(?:to|lon) tieng(?: nhac)? (?:len|hon)|(?:chinh|van|cho) " + SOUND + " (?:to|lon) (?:len|hon))" + SMALL_STEP);
    private static final Pattern VOLUME_DOWN = Pattern.compile(
            "(?:(?:ha|giam) " + SOUND + "(?: xuong| bot)?|(?:van|chinh) (?:nho|be) " + SOUND + "(?: lai| xuong)?"
            + "|nho tieng(?: nhac)? (?:lai|xuong|di|hon)|(?:chinh|van|cho) " + SOUND + " nho (?:lai|xuong|hon|di))" + SMALL_STEP);
    private static final Pattern BRIGHTNESS = Pattern.compile(
            "(tang|ha|giam) (?:do )?sang(?: man hinh)?(?: (len|xuong))?" + SMALL_STEP);
    private static final Pattern SCREEN_CHANGE = Pattern.compile(
            "(?:cho|lam|chinh) " + SCREEN + " (sang (?:len|hon)|toi (?:xuong|hon|di))" + SMALL_STEP);

    // Require a specific subject and an intensity marker. Bare “tối quá” might refer to
    // the room, “nhạc nhỏ” to a title. Never infer an absolute target or a second action.
    private static final String FEEDBACK_START = "(?:oi[, ]+)?(?:ban oi[, ]+)?";
    private static final String FEEDBACK_END = "( qua)?(?: roi)?(?:,? (?:nha|nhe|a))?";
    private static final Pattern SOUND_LEVEL = Pattern.compile(FEEDBACK_START
            + SOUND + "(?: dang)? (?:(hoi|qua) )?(lon|to|on|nho|be)" + FEEDBACK_END);
    private static final Pattern SCREEN_LEVEL = Pattern.compile(FEEDBACK_START
            + SCREEN + "(?: dang)? (?:(hoi|qua) )?(toi|mo|sang|choi)" + FEEDBACK_END);

    private static final Pattern LEVEL = Pattern.compile(FEEDBACK_START
            + "(am luong|do sang(?: man hinh)?)(?: dang)? (?:(hoi|qua) )?(cao|thap)" + FEEDBACK_END);

    private static String adjustment(String folded) {
        var level = LEVEL.matcher(folded);
        if (level.matches() && (level.group(2) != null || level.group(4) != null)) {
            boolean lower = level.group(3).equals("cao");
            if (level.group(1).equals("am luong")) return lower ? "giảm âm lượng" : "tăng âm lượng";
            return lower ? "giảm độ sáng" : "tăng độ sáng";
        }
        var sound = SOUND_LEVEL.matcher(folded);
        if (sound.matches() && (sound.group(1) != null || sound.group(3) != null)) {
            return switch (sound.group(2)) {
                case "nho", "be" -> "tăng âm lượng";
                default -> "giảm âm lượng";
            };
        }
        var screen = SCREEN_LEVEL.matcher(folded);
        if (screen.matches() && (screen.group(1) != null || screen.group(3) != null)) {
            return switch (screen.group(2)) {
                case "toi", "mo" -> "tăng độ sáng";
                default -> "giảm độ sáng";
            };
        }
        return null;
    }

    static String match(String raw, boolean question) {
        if (raw.length() > 160) return null;
        String folded = CommandParser.foldAccents(raw);
        if (folded.length() != raw.length()) return null;
        if (!question && !raw.endsWith(" à") && !raw.contains("nhắc ") && !raw.contains("nhớ") && !raw.contains(" ổn")) {
            String adjustment = adjustment(folded);
            if (adjustment != null) return adjustment;
        }
        String alarm = ClockInput.spokenAlarm(raw, folded);
        if (alarm != null) return alarm;
        var action = ACTION.matcher(folded);
        if (!action.matches()) return null;
        String verb = action.group(1);
        // Keep accents, e.g. “bây giờ” must never turn into “bảy giờ”.
        String original = raw.substring(action.start(1), action.end(1));
        String argument = raw.substring(action.start(2), action.end(2));
        if (verb.startsWith("danh thuc ")) original = "đặt báo thức";
        String core = original + " " + argument;
        if ((verb.startsWith("dat") || verb.startsWith("hen") || verb.startsWith("danh thuc ")
                || verb.equals("bao thuc") || verb.equals("dem nguoc")) && ClockInput.valid(core)) return core;
        if (TORCH.matcher(action.group(2)).matches()) {
            if (verb.equals("bat") || verb.equals("mo")) return "bật đèn pin";
            if (verb.equals("tat") && !action.group(2).endsWith(" len")) return "tắt đèn pin";
        }
        String request = verb + " " + action.group(2);
        if (VOLUME_UP.matcher(request).matches()) return "tăng âm lượng";
        if (!original.equals("nhớ") && VOLUME_DOWN.matcher(request).matches()) return "giảm âm lượng";
        var screen = SCREEN_CHANGE.matcher(request);
        if (screen.matches()) return screen.group(1).startsWith("sang") ? "tăng độ sáng" : "giảm độ sáng";
        var light = BRIGHTNESS.matcher(request);
        if (light.matches()) {
            if (verb.equals("tang")) return "xuong".equals(light.group(2)) ? null : "tăng độ sáng";
            return "len".equals(light.group(2)) ? null : "giảm độ sáng";
        }
        var device = DeviceInput.parse(core);
        if (device == null) return null;
        return switch (device.kind()) {
            // Directions have their own parser and destination names must not be changed.
            case DIRECTIONS, INVALID_DESTINATION -> null;
            default -> core;
        };
    }
}

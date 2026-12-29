package vn.jovi.assistant;

import android.content.Context;
import android.os.PowerManager;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A local, read-only suggestion. No user text is kept or interpolated. Only numerical
 * durations, the device clock and Android's thermal status can affect the reply.
 */
record ContextHint(Kind kind, int minutes) {
    enum Kind { BEDTIME, STUDY, HEAT, TOMORROW, AGENDA }

    private static final String ME = SpokenActions.ME;
    private static final String NOW = "(?:(?:bay gio|gio|toi nay),? )?";
    private static final String END = "(?: roi)?(?:,? (?:a|nhi|day|thoi|vay|the))?";
    private static final String ASK = "(?:(?:cho " + ME + " (?:hoi|biet|xem)|"
            + "(?:xem|coi|kiem tra)(?: " + SpokenActions.HELP + ")?|tom tat) )?";
    private static final Pattern BEDTIME = Pattern.compile(
            NOW + "(?:" + ME + " )?(?:(?:muon|can|dinh|tinh|phai) (?:di )?ngu(?: som)?"
            + "|(?:sap|chuan bi) ngu|(?:dang )?buon ngu(?: qua| lam)?|(?:da )?(?:den|toi) gio (?:di )?ngu|di ngu som)" + END
            + "|i(?: am|['’]m) sleepy|i (?:want|need) to (?:go to bed|sleep)");
    private static final Pattern HOUR_AND_HALF = Pattern.compile(
            "([0-9]{1,2}|" + SpokenNumber.UNDER_100 + ") (?:gio|tieng) ruoi");
    private static final Pattern STUDY = Pattern.compile(
            NOW + "(?:" + ME + " )?(?:(?:muon|can|dinh|tinh|phai|sap|chuan bi|dang) "
            + "(?:bat dau |tap trung (?:de )?)?(?:hoc(?: bai| tap)?|on (?:thi|bai))"
            + "|(?:den|toi) gio hoc(?: bai)?|tap trung hoc(?: bai)?|hoc bai thoi)"
            + "(?: (?:trong |khoang )?([a-z0-9 ]{1,56} (?:phut|gio|tieng|ruoi)))?" + END
            + "|i (?:want|need) to study(?: for ([0-9][0-9a-z ]{0,35} (?:minutes?|hours?)))?");
    private static final String PHONE = "(?:dien thoai|may)(?: (?:cua )?" + ME + "| nay)?";
    private static final Pattern HEAT = Pattern.compile(
            "(?:(?:(?:sao|tai sao|vi sao) )?" + PHONE + " (?:dang (?:bi )?|bi |lai )?"
            + "(?:hoi |rat |qua )?nong(?: qua| lam| len| ghe| du| bat thuong)?(?: roi)?"
            + "(?:,? (?:vay|the|phai lam sao|lam sao bay gio|nen lam gi))?"
            + "|" + PHONE + " co (?:bi )?(?:qua )?nong (?:qua )?khong"
            + "|(?:lam sao (?:de )?|cach )(?:lam mat|ha nhiet) " + PHONE + ")"
            + "|my phone (?:is|feels) (?:too hot|hot|overheating)");
    private static final Pattern TOMORROW = Pattern.compile(
            ASK + "(?:ngay )?mai,? (?:la )?(?:thu (?:may|gi)|ngay (?:may(?: thang may)?|bao nhieu))" + END
            + "|what (?:day|date) is (?:it )?tomorrow|what(?: is|['’]s) tomorrow['’]s date");
    private static final String DAY = "(?:ngay )?mai";
    private static final String TASK = "(?:lich(?: hen| lam viec| ca nhan| hoc)?|viec(?: can lam)?|cuoc hen)";
    private static final Pattern AGENDA = Pattern.compile(
            ASK + "(?:(?:(?:" + ME + " muon )?(?:mo|xem) )?" + TASK + "(?: cua " + ME + ")? (?:vao )?" + DAY
            + "(?: cua " + ME + ")?(?: (?:the nao|nhu the nao|co gi|ra sao))?"
            + "|" + DAY + ",? (?:" + ME + " )?co " + TASK + " (?:(?:gi|nao)(?: (?:can|phai) lam)?(?: khong)?|khong)"
            + "|" + ME + " co " + TASK + " (?:gi|nao) (?:vao )?" + DAY + "(?: khong)?"
            + "|" + DAY + ",? " + ME + " (?:(?:can|phai) lam gi|co gi (?:can|phai) lam(?: khong)?))" + END
            + "|what(?: is|['’]s) on my (?:calendar|schedule) tomorrow|tomorrow['’]s (?:agenda|schedule)");

    static ContextHint match(String raw, String words) {
        if (BEDTIME.matcher(words).matches()) return new ContextHint(Kind.BEDTIME, 0);
        var study = STUDY.matcher(words);
        if (study.matches()) {
            String duration = study.group(1) == null ? study.group(2) : study.group(1);
            int minutes = studyMinutes(raw, duration);
            return minutes > 0 ? new ContextHint(Kind.STUDY, minutes) : null;
        }
        // “Mày nóng” or “mây nóng” must not be treated as a device report.
        if (HEAT.matcher(words).matches() && !raw.contains("mày") && !raw.contains("mây"))
            return new ContextHint(Kind.HEAT, 0);
        if (TOMORROW.matcher(words).matches()) return new ContextHint(Kind.TOMORROW, 0);
        if (AGENDA.matcher(words).matches()) return new ContextHint(Kind.AGENDA, 0);
        return null;
    }

    private static int studyMinutes(String raw, String duration) {
        if (duration == null) return 25;
        // “Học bây giờ” means study now. With no diacritics, “bay gio” is ambiguous.
        if (duration.contains("bay gio")) {
            int offset = CommandParser.foldAccents(raw).lastIndexOf("bay gio");
            if (duration.equals("bay gio") && raw.startsWith("bây giờ", offset)) return 25;
            if (!raw.startsWith("bảy giờ", offset)) return 0;
        }
        var half = HOUR_AND_HALF.matcher(duration);
        if (half.matches()) duration = half.group(1) + " giờ 30 phút";
        // Let the same parser used for the suggested timer check the whole duration and its limit.
        return ClockInput.timerSeconds("hẹn giờ " + duration) / 60;
    }

    String reply(Context context) {
        if (!WakeService.canHearCommand(context)) return context.getString(R.string.wake_unlock);
        var resources = context.getResources();
        var locale = resources.getConfiguration().getLocales().get(0);
        return switch (kind) {
            case BEDTIME -> context.getString(R.string.hint_bedtime,
                    LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm", locale)));
            case STUDY -> resources.getQuantityString(R.plurals.hint_study, minutes, minutes);
            case HEAT -> context.getString(thermalMessage(thermalStatus(context)));
            case TOMORROW -> context.getString(R.string.hint_tomorrow, tomorrow(LocalDate.now(), locale));
            // No calendar access or private task titles in speech. Use the label shown in the planner.
            case AGENDA -> context.getString(R.string.hint_agenda, tomorrow(LocalDate.now(), locale),
                    context.getString(R.string.planner_next));
        };
    }

    static String tomorrow(LocalDate today, Locale locale) {
        return today.plusDays(1).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale));
    }

    private static int thermalStatus(Context context) {
        try {
            var power = context.getSystemService(PowerManager.class);
            return power == null ? -1 : power.getCurrentThermalStatus();
        } catch (RuntimeException unavailable) {
            return -1;
        }
    }

    // Android reports throttling severity, not a temperature or its cause.
    static int thermalMessage(int status) {
        return switch (status) {
            case PowerManager.THERMAL_STATUS_NONE -> R.string.hint_heat_none;
            case PowerManager.THERMAL_STATUS_LIGHT, PowerManager.THERMAL_STATUS_MODERATE -> R.string.hint_heat;
            case PowerManager.THERMAL_STATUS_SEVERE, PowerManager.THERMAL_STATUS_CRITICAL,
                    PowerManager.THERMAL_STATUS_EMERGENCY, PowerManager.THERMAL_STATUS_SHUTDOWN -> R.string.hint_heat_high;
            default -> R.string.hint_heat_unknown;
        };
    }
}

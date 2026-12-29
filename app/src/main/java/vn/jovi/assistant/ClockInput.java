package vn.jovi.assistant;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.regex.Pattern;

/** Parses complete clock commands. A partial match must never set an alarm or timer. */
final class ClockInput {
    private static final Pattern ALARM = Pattern.compile(
            "^(?:(?:dat |hen )?bao thuc|set (?:an )?alarm)(?: (?:luc|at|for))?\\b");
    private static final Pattern TIMER = Pattern.compile(
            "^(?:(?:dat )?hen gio|dem nguoc|(?:set|start) (?:a )?timer)(?: (?:trong|for))?\\b");
    private static final String TIME_NUMBER = "(?:[0-9]{1,2}|" + SpokenNumber.UNDER_100 + ")";
    private static final Pattern TIME = Pattern.compile(
            "(" + TIME_NUMBER + ")(?::([0-9]{2})|h([0-9]{1,2})?| gio(?: (ruoi|" + TIME_NUMBER + ")(?: phut)?)?)?"
                    + "(?: ?(sang|trua|chieu|toi|dem|a\\.?m|p\\.?m))?");
    private static final String DATE = "(?:ngay mai|mai|hom nay|tomorrow|today)";
    private static final Pattern DATE_FIRST = Pattern.compile(
            "^(?:(sang|trua|chieu|toi|dem) )?(" + DATE + "),? (?:luc |at )?");
    private static final Pattern DATE_LAST = Pattern.compile(" (" + DATE + ")$");
    private static final Pattern DURATION = Pattern.compile(
            "([0-9]{1,5}|" + SpokenNumber.UNDER_100 + ") (gio|tieng|phut|giay|hours?|minutes?|seconds?)(?: (?:va |and )?|$)");

    // Convert only an entire wake-up request. In particular “gọi tôi dậy” is not a
    // contact lookup, and “gọi Mai” or “nhắc tôi gọi mẹ” must never be an alarm.
    private static final String WHEN = "(?:(?:sang|trua|chieu|toi|dem) )?(?:ngay mai|mai|hom nay)";
    private static final String WAKE_ME = "(?:goi " + SpokenActions.ME + " day|danh thuc " + SpokenActions.ME + ")";
    private static final String WAKE_VERB = "(?:nho |hay )?(?:" + WAKE_ME
            + "|(?:dat|hen) bao thuc(?: " + SpokenActions.HELP + ")?)";
    private static final String WAKE_END = SpokenActions.SUFFIX + "(?:,? a)?";
    private static final Pattern WHEN_FIRST = Pattern.compile(SpokenActions.PREFIX
            + "(?:vao )?(?:luc )?(.+?),? " + WAKE_VERB + WAKE_END);
    private static final Pattern WHEN_LAST = Pattern.compile(SpokenActions.PREFIX
            + "(?:(" + WHEN + "),? )?" + WAKE_VERB + "(?: vao)?(?: luc)? (.+?)" + WAKE_END);
    private static final Pattern NEED_TIME = Pattern.compile(SpokenActions.PREFIX + "(?:nho )?" + WAKE_ME + WAKE_END);
    private static final Pattern HOUR = Pattern.compile("\\b(?:[0-9]{1,2}(?:h[0-9]{0,2}|:[0-9]{2})?|gio)\\b");
    private static final Pattern NEGATIVE = Pattern.compile("\\b(?:dung|khong|huy|thoi|khoi)\\b");

    private static final Pattern CALL_TO_WAKE = Pattern.compile("^goi " + SpokenActions.ME + " day\\b");

    static boolean wakeUpRequest(String phrase) {
        return CALL_TO_WAKE.matcher(CommandParser.foldAccents(CommandParser.command(phrase))).find();
    }

    static String spokenAlarm(String raw, String folded) {
        if (!folded.contains(" day") && !folded.contains("thuc")) return null;
        if (NEED_TIME.matcher(folded).matches()) return "đặt báo thức";
        String when;
        var first = WHEN_FIRST.matcher(folded);
        if (first.matches()) {
            when = raw.substring(first.start(1), first.end(1));
        } else {
            var last = WHEN_LAST.matcher(folded);
            if (!last.matches()) return null;
            String day = last.group(1) == null ? "" : raw.substring(last.start(1), last.end(1)) + " ";
            when = day + raw.substring(last.start(2), last.end(2));
        }
        // Keep the original diacritics so “bây giờ” cannot become “bảy giờ”.
        String time = CommandParser.foldAccents(when);
        if (!HOUR.matcher(time).find() || NEGATIVE.matcher(time).find() || when.contains("tôi")) return null;
        String alarm = "đặt báo thức " + when;
        return requestedAlarm(alarm) == null ? null : alarm;
    }

    enum Day { NEXT, TODAY, TOMORROW }

    record Alarm(LocalTime time, Day day) {
        LocalDate date(ZonedDateTime now) {
            return switch (day) {
                case TODAY -> now.toLocalDate();
                case TOMORROW -> now.toLocalDate().plusDays(1);
                case NEXT -> time.isAfter(now.toLocalTime()) ? now.toLocalDate() : now.toLocalDate().plusDays(1);
            };
        }

        boolean sameRequest(ZonedDateTime shown, ZonedDateTime confirmed) {
            return shown.getZone().equals(confirmed.getZone())
                    && shown.toLocalDate().equals(confirmed.toLocalDate())
                    && date(shown).equals(date(confirmed))
                    && canSet(shown) == canSet(confirmed);
        }

        // Android's one-shot alarm intent only carries hour/minute. EXTRA_DAYS would repeat weekly.
        boolean canSet(ZonedDateTime now) {
            var target = date(now).atTime(time);
            if (now.getZone().getRules().getValidOffsets(target).size() != 1) return false;
            // Avoid the current minute and allow for a small handoff delay to Clock.
            if (target.toLocalDate().equals(now.toLocalDate())) return target.atZone(now.getZone()).isAfter(now.plusSeconds(5));
            // On the day clocks move back, the same display time can still occur again today.
            return now.toLocalTime().withSecond(0).withNano(0).isAfter(time)
                    && now.getZone().getRules().getValidOffsets(now.toLocalDate().atTime(time)).size() == 1;
        }
    }

    private static boolean meansNow(String command) {
        return java.text.Normalizer.normalize(CommandParser.command(command), java.text.Normalizer.Form.NFC)
                .contains("bây giờ");
    }

    private static String normalize(String command) {
        return CommandParser.foldAccents(CommandParser.command(command))
                .replaceFirst("^(?:hay|vui long|lam on|please) ", "");
    }

    enum Missing {
        ALARM, DURATION;

        String complete(String answer) {
            String combined = (this == ALARM ? "đặt báo thức " : "hẹn giờ ") + CommandParser.command(answer);
            return valid(combined) ? combined : null;
        }
    }

    static Missing missing(String command) {
        String text = normalize(command);
        if (ALARM.matcher(text).matches()) return Missing.ALARM;
        if (TIMER.matcher(text).matches()) return Missing.DURATION;
        return null;
    }

    static boolean valid(String command) {
        return requestedAlarm(command) != null || timerSeconds(command) > 0;
    }

    static boolean handles(String command) {
        String text = normalize(command);
        return ALARM.matcher(text).find() || TIMER.matcher(text).find();
    }

    // Legacy callers can only represent times. Never discard an explicit date for them.
    static LocalTime alarm(String command) {
        Alarm alarm = requestedAlarm(command);
        return alarm != null && alarm.day() == Day.NEXT ? alarm.time() : null;
    }

    static Alarm requestedAlarm(String command) {
        // “Bây giờ” means “now”. Accent folding alone would mistake it for “bảy giờ” (7 o’clock).
        if (meansNow(command)) return null;
        String text = normalize(command);
        var prefix = ALARM.matcher(text);
        if (!prefix.find()) return null;
        String rest = text.substring(prefix.end()).trim();
        Day day = Day.NEXT;
        var first = DATE_FIRST.matcher(rest);
        var last = DATE_LAST.matcher(rest);
        if (first.find()) {
            day = day(first.group(2));
            rest = rest.substring(first.end());
            if (first.group(1) != null && !rest.endsWith(" " + first.group(1))) rest += " " + first.group(1);
        } else if (last.find()) {
            day = day(last.group(1));
            rest = rest.substring(0, last.start());
        }
        // A trailing “không” is a question, not an instruction to set midnight.
        if (rest.equals("khong") || rest.endsWith(" khong")) return null;
        var time = TIME.matcher(rest);
        if (!time.matches()) return null;
        int hour = SpokenNumber.parse(time.group(1));
        int minute = 0;
        for (int group = 2; group <= 4; group++) {
            String value = time.group(group);
            if (value != null) minute = value.equals("ruoi") ? 30 : SpokenNumber.parse(value);
        }
        if (hour < 0 || hour > 23 || minute < 0 || minute > 59) return null;
        String period = time.group(5);
        if (period != null) {
            if (hour < 1 || hour > 12) return null;
            hour = switch (period) {
                case "trua" -> hour >= 11 ? hour : hour <= 2 ? hour + 12 : -1;
                case "dem" -> hour <= 4 ? hour : hour >= 9 ? (hour + 12) % 24 : -1;
                case "toi" -> hour >= 5 ? (hour + 12) % 24 : -1;
                case "chieu" -> hour <= 7 ? hour + 12 : -1;
                case "pm", "p.m" -> hour % 12 + 12;
                default -> hour % 12;
            };
            if (hour < 0) return null;
        }
        return new Alarm(LocalTime.of(hour, minute), day);
    }

    private static Day day(String date) {
        return date.equals("hom nay") || date.equals("today") ? Day.TODAY : Day.TOMORROW;
    }

    static int timerSeconds(String command) {
        if (meansNow(command)) return 0;
        String text = normalize(command);
        var prefix = TIMER.matcher(text);
        if (!prefix.find()) return 0;
        String duration = text.substring(prefix.end()).trim();
        if (duration.equals("nua gio") || duration.equals("nua tieng")) return 1800;
        var part = DURATION.matcher(duration);
        int total = 0, previousUnit = 86400, offset = 0;
        while (offset < duration.length()) {
            if (!part.region(offset, duration.length()).lookingAt()) return 0;
            int count = SpokenNumber.parse(part.group(1));
            int unit = switch (part.group(2)) {
                case "gio", "tieng", "hour", "hours" -> 3600;
                case "phut", "minute", "minutes" -> 60;
                default -> 1;
            };
            if (unit >= previousUnit || count < 0) return 0;
            total += count * unit;
            if (total > 86400) return 0;
            previousUnit = unit;
            offset = part.end();
        }
        return total;
    }
}

package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Keep only two recent device topic IDs and timestamps. Never retain dictated text. */
final class ShortDialogue {
    enum Topic {
        BATTERY("pin còn bao nhiêu"), VOLUME("âm lượng hiện tại"),
        TIME("mấy giờ rồi"), DATE("hôm nay là thứ mấy");
        final String query;
        Topic(String query) { this.query = query; }
    }

    private static final Pattern CHANGE = Pattern.compile(
            "(?:(?:what about|how about|and) (?:the )?|(?:the |vay )?con |(?:a[, ]+)?(?:y (?:toi|minh|tui) la|toi noi nham|nham roi|khong phai)[, ]+)"
            + "(?:la )?(.+?)(?: thi sao| thi the nao| nhe| co)?");
    private static final Pattern REPEAT = Pattern.compile(
            "(?:noi lai|nhac lai|kiem tra lai|xem lai|doc lai|noi lai lan nua)(?: giup minh| di| nhe)?"
            + "|(?:bay gio|gio|hien tai) thi sao|repeat(?: that)?|check again");
    private static final Pattern INCOMPLETE = Pattern.compile(
            "(?:con |the |vay )?(?:cai do|cai kia|no|cai nay)(?: thi sao)?|lam lai|lam lai di|nhu cu"
            + "|(?:a[, ]+)?y (?:toi|minh|tui) la(?: .*)?|(?:a[, ]+)?(?:nham roi|toi noi nham|khong phai)(?:[, ].*)?");
    private static final Pattern BACK = Pattern.compile(
            "(?:quay lai|xem lai|nhac lai|noi lai) (?:cau|chu de|muc|cai) (?:hoi )?(?:truoc do|truoc)"
            + "|(?:go back to|repeat|check) (?:the )?previous (?:question|topic|one)");
    private Topic before;
    private long beforeAt;
    private Topic topic;
    private long since;

    void clear() { topic = null; before = null; }

    private static Topic topicOf(String phrase) {
        var device = DeviceInput.parse(phrase);
        if (device != null) return switch (device.kind()) {
            case BATTERY -> Topic.BATTERY;
            case VOLUME_READ -> Topic.VOLUME;
            default -> null;
        };
        return switch (QuestionRoute.classify(phrase)) {
            case TIME -> Topic.TIME;
            case DATE -> Topic.DATE;
            default -> null;
        };
    }

    static boolean incomplete(String folded) {
        return BACK.matcher(folded).matches() || REPEAT.matcher(folded).matches() || INCOMPLETE.matcher(folded).matches()
                || folded.matches("(?:con )?(?:may|bao nhieu) phan tram(?: roi| vay)?|(?:pin|am luong) (?:hay|hoac|va) (?:am luong|pin)")
                || folded.matches("(?:the |vay )?con .+ thi sao");
    }

    // Null requests clarification. Corrections are never fed verbatim to a command handler.
    String resolve(String phrase, long now) {
        Topic previous = now >= since && now - since < 90_000L ? topic : null;
        Topic older = previous != null && now >= beforeAt && now - beforeAt < 90_000L ? before : null;
        long priorAt = since, olderAt = beforeAt;
        clear();
        if (SensitiveData.privateQuery(phrase)) return phrase;
        String folded = CommandParser.foldAccents(CommandParser.command(phrase));
        if (BACK.matcher(folded).matches()) {
            if (older==null) return null;
            topic=older;
            since=olderAt;
            before=previous;
            beforeAt=priorAt;
            return older.query;
        }
        before=older;
        beforeAt=olderAt;
        var change = CHANGE.matcher(folded);
        if (REPEAT.matcher(folded).matches()) {
            if (previous == null) return null;
            topic = previous;
            return topic.query;
        }
        if (change.matches()) {
            Topic target = switch (change.group(1)) {
                case "pin", "muc pin", "pin may", "battery", "phan tram pin" -> Topic.BATTERY;
                case "am luong", "tieng loa", "volume", "loa", "muc am luong" -> Topic.VOLUME;
                case "gio", "thoi gian", "time", "may gio" -> Topic.TIME;
                case "ngay", "ngay thang", "date", "thu", "ngay hom nay" -> Topic.DATE;
                default -> null;
            };
            if (target != null) {
                if (previous != null && previous != target) { before=previous; beforeAt=priorAt; }
                topic = target;
                since = now;
                return target.query;
            }
            if (!folded.startsWith("how about ") && !folded.startsWith("what about ") && !folded.startsWith("and ") && !folded.startsWith("con ") && !folded.startsWith("the con ") && !folded.startsWith("vay con ")) return null;
        }
        if (previous == Topic.BATTERY || previous == Topic.VOLUME) {
            if (folded.matches("(?:con )?(?:may|bao nhieu) phan tram(?: roi| vay)?")) {
                topic = previous;
                return topic.query;
            }
        }
        if (incomplete(folded) && !WeatherContext.followUp(folded) && !WebSummary.weather(phrase)) return null;
        topic = topicOf(phrase);
        if (topic == null) before=null;
        else if (previous != null && previous != topic) { before=previous; beforeAt=priorAt; }
        since = now;
        return phrase;
    }
}

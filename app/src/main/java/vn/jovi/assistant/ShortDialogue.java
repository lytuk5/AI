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

    private static final long MAX_AGE_MS = 90_000L;
    private static final String ME = "(?:toi|minh|tui|to|em|anh|chi)";
    private static final String CORRECTION = "(?:(?:a|khong|khong dung|nham roi|khoan|khoan da|xin loi|wait|no|sorry)[, ]+)?"
            + "(?:y " + ME + " (?:(?:muon )?hoi )?la|" + ME + " (?:noi|hoi) nham|nham roi"
            + "|khong[, ]+" + ME + " (?:muon )?hoi(?: ve)?"
            + "|i (?:mean|meant|asked about))";
    // A separate, narrower grammar for interrupting speech. Never use partial
    // recognition or a free-form suffix as the next request.
    private static final Pattern SPOKEN_CHANGE = Pattern.compile(
            "(?:(?:a|khong|khoan|khoan da|nham roi|xin loi|no|sorry|wait)[, ]+)?"
            + "(?:y " + ME + " (?:(?:muon )?hoi )?la|i (?:mean|meant))[, ]+"
            + "(?:the )?(.+?)(?: co| ma| nhe| nha| please)?");
    private static final Pattern STARTED_CHANGE = Pattern.compile(
            "(?:(?:a|khong|khoan|khoan da|nham roi|xin loi|no|sorry|wait)[, ]+)?"
            + "(?:y " + ME + "|i (?:mean|meant))(?:[, ].*)?");
    private static final Pattern REPLACE = Pattern.compile(
            "(?:khong phai (?:la )?|not (?:the )?)(.+?)(?:, *| )"
            + "(?:ma (?:la )?|y " + ME + " la |but (?:the )?|i meant (?:the )?)(.+?)(?: co| ma| nhe)?");
    private static final String HOW_ABOUT = "(?:thi sao(?: nhi| vay| ta| ha)?|thi the nao(?: nhi)?|nua thi sao)";
    private static final Pattern CHANGE = Pattern.compile(
            "(?:(?:what about|how about|and) (?:the )?|(?:(?:the|vay)[, ]+)?con |"
            + ME + " (?:muon )?hoi (?:ve|lai ve) |" + CORRECTION + "[, ]+)"
            + "(?:la |the )?(.+?)(?: " + HOW_ABOUT + "| ra sao| nhe| nha| co| ma| please)?");
    private static final Pattern SHORT_CHANGE = Pattern.compile(
            "(?:(?:the|vay)[, ]+)?(.+?) " + HOW_ABOUT);
    private static final Pattern REPEAT = Pattern.compile(
            "(?:(?:" + ME + " )?(?:chua nghe ro|nghe khong ro|chua nghe kip|nghe chua kip)[, ]+)?"
            + "(?:(?:ban|cau|xin|vui long|lam on) )?(?:noi lai|nhac lai|kiem tra lai|xem lai|doc lai|cho " + ME + " nghe lai)"
            + "(?: (?:mot )?lan nua| (?:cau|cau tra loi) (?:vua roi|vua nay|luc nay))?"
            + "(?: (?:giup|gium|dum|cho) " + ME + ")?(?: di| nhe| voi| duoc khong)?"
            + "|(?:" + ME + " )?(?:chua nghe ro|nghe khong ro|chua nghe kip|nghe chua kip)"
            + "|(?:bay gio|gio|hien tai) thi sao|(?:vua roi|luc nay|hoi nay|nay) ban (?:noi|bao) gi(?: ay nhi| the)?"
            + "|(?:ban |cau )?(?:noi lai|nhac lai|doc lai) (?:cho |giup |dum |gium )?" + ME + " (?:nghe )?(?:mot )?lan nua(?: nhe| di| voi| duoc khong)?"
            + "|(?:sorry[, ]+)?i (?:didn['’]t|did not) (?:hear|catch) that"
            + "|(?:(?:can|could) you )?(?:please )?(?:repeat(?: that)?|check again|say that again)(?: please)?");
    private static final Pattern PERCENT = Pattern.compile(
            "(?:(?:the |vay )?con(?: lai)? |dang (?:o )?muc )?(?:may|bao nhieu|bao nhiu) (?:phan tram|%)"
            + "(?: roi| vay| nhi| the| a| vay nhi)?|what percentage(?: is that)?");
    // A bare quantity only has a meaning after one of the two percentage answers.
    private static final Pattern QUANTITY = Pattern.compile(
            "(?:(?:the|vay|bay gio|hien tai)[, ]+)?(?:(?:luc nay|hoi nay|nay|vua roi) (?:ban (?:noi|bao) )?)?"
            + "(?:la |con |con lai |dang o muc )?(?:bao nhieu|bao nhiu|nhieu|nhiu)(?: phan tram)?"
            + "(?: ay nhi| the| vay| vay nhi| vay ta| roi| nhi| ha| the nhi| co)?"
            + "|how much(?: is that| was that| was it)?(?: again)?");
    private static final Pattern INCOMPLETE = Pattern.compile(
            "(?:con |the |vay )?(?:cai do|cai kia|no|cai nay)(?: thi sao)?|lam lai|lam lai di|nhu cu"
            + "|(?:" + CORRECTION + "|khong phai)(?:[, ].*)?");
    private static final Pattern BACK = Pattern.compile(
            "(?:quay lai|xem lai|nhac lai|noi lai|tro lai) (?:cau|chu de|muc|cai) (?:hoi )?(?:truoc do|truoc)(?: di| nhe| voi)?"
            + "|(?:quay lai |tro lai |noi lai |nhac lai )?(?:cau|chu de) (?:hoi )?(?:truoc nua|truoc do|vua truoc)(?: di| nhe| voi)?"
            + "|(?:go back to|repeat|check) (?:the )?previous (?:question|topic|one)");
    private Topic before;
    private long beforeAt;
    private Topic topic;
    private long since;

    void clear() { topic = null; before = null; }

    boolean active(long now) { return topic != null && now >= since && now - since < MAX_AGE_MS; }

    // Previewing a hands-free reply must never advance a turn or renew its deadline.
    ShortDialogue copy() {
        var other = new ShortDialogue();
        other.topic = topic;
        other.since = since;
        other.before = before;
        other.beforeAt = beforeAt;
        return other;
    }

    static Topic topicOf(String phrase) {
        if (phrase == null) return null;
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

    private static Topic namedTopic(String name) {
        return switch (name) {
            case "pin", "muc pin", "pin may", "pin dien thoai", "battery", "phan tram pin" -> Topic.BATTERY;
            case "am luong", "am luong loa", "tieng loa", "volume", "loa", "muc am luong", "media volume" -> Topic.VOLUME;
            case "gio", "thoi gian", "time", "may gio", "gio hien tai" -> Topic.TIME;
            case "ngay", "ngay thang", "date", "thu", "ngay hom nay", "thu may", "ngay may" -> Topic.DATE;
            // A complete correction may itself be a question. Only keep its local ID.
            default -> topicOf(SpokenQuestions.match(name));
        };
    }

    static boolean changeStarted(String text) {
        return text != null && text.length() <= 140
                && STARTED_CHANGE.matcher(CommandParser.foldAccents(CommandParser.command(text))).matches();
    }

    static Topic spokenChange(String text) {
        if (!changeStarted(text) || SensitiveData.privateQuery(text)) return null;
        var change = SPOKEN_CHANGE.matcher(CommandParser.foldAccents(CommandParser.command(text)));
        return change.matches() ? namedTopic(change.group(1)) : null;
    }

    static boolean incomplete(String folded) {
        return BACK.matcher(folded).matches() || REPEAT.matcher(folded).matches() || INCOMPLETE.matcher(folded).matches()
                || PERCENT.matcher(folded).matches() || QUANTITY.matcher(folded).matches()
                || folded.matches("(?:pin|am luong) (?:hay|hoac|va) (?:am luong|pin)")
                || folded.matches("(?:the |vay )?con .+ thi sao");
    }

    // Null requests clarification. Corrections are never fed verbatim to a command handler.
    String resolve(String phrase, long now) {
        Topic previous = active(now) ? topic : null;
        Topic older = previous != null && now >= beforeAt && now - beforeAt < MAX_AGE_MS ? before : null;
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
        boolean quantity = PERCENT.matcher(folded).matches() || QUANTITY.matcher(folded).matches();
        if (REPEAT.matcher(folded).matches() || quantity && (previous == Topic.BATTERY || previous == Topic.VOLUME)) {
            if (previous == null) return null;
            topic = previous;
            since = priorAt;
            return topic.query;
        }
        var change = CHANGE.matcher(folded);
        var shorter = SHORT_CHANGE.matcher(folded);
        var replace = REPLACE.matcher(folded);
        Topic target = null;
        if (replace.matches()) {
            Topic unwanted = namedTopic(replace.group(1));
            target = namedTopic(replace.group(2));
            if (unwanted == null || target == null || unwanted == target) return null;
        } else if (change.matches()) {
            target = namedTopic(change.group(1));
        } else if (shorter.matches()) {
            target = namedTopic(shorter.group(1));
        }
        if (target == null && incomplete(folded) && !WeatherContext.followUp(folded) && !WebSummary.weather(phrase))
            return null;
        topic = target == null ? topicOf(phrase) : target;
        if (topic == null) before=null;
        else if (previous != null && previous != topic) { before=previous; beforeAt=priorAt; }
        since = now;
        return target == null ? phrase : target.query;
    }
}

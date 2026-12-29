package vn.jovi.assistant;

import java.util.regex.Pattern;

/**
 * Handle colloquial requests locally. Only fresh commands enter this class.
 * The returned phrases use existing handlers, including their confirmation and
 * per-app permission checks. No user-supplied text becomes a new search term.
 */
final class NaturalPhrases {
    private NaturalPhrases() {}

    private static final String PERSON = "(?:toi|minh|tao|to|tui|em|anh|chi)";
    private static final String SITE = "(?:you ?tube|iu tup|diu tup|du tup)";
    private static final Pattern COURTESY = Pattern.compile(
            "^(?:oi[, ]+)?(?:(?:hay|vui long|lam on|giup " + PERSON + "|ban(?: co the)?|co the|please|(?:can|could|would) you(?: please)?)[, ]+)?");
    private static final Pattern END = Pattern.compile(
            "(?:,? (?:cho|giup|dum|gium) " + PERSON + ")?(?:,? (?:di|nha|voi|please|duoc khong|for me)|(?<!nhac) nhe|, nhe)?$");

    private static final Pattern LIGHT_REQUEST = Pattern.compile(
            "(?:(?:jovi[, ]+)?oi[, ]+)?(?:toi qua[, ]+(?:mo|bat) (?:cai )?den(?: pin)?(?: len)?(?: (?:giup|gium|cho|ho) " + PERSON + ")?"
            + "|cho " + PERSON + " (?:mot )?(?:chut|it|ti|xiu) anh sang)"
            + "(?:,? (?:di|nhe|nha|voi|duoc khong))?");

    private static final Pattern MUSIC = Pattern.compile(
            "(?:mo " + SITE + "(?:,? (?:roi|va))?,? )?"
            + "(?:" + PERSON + " (?:muon|thich) nghe|(?:mo |bat |phat )?cho " + PERSON + " nghe|"
            + "(?:mo|bat|phat|tim(?: kiem)?|kiem)(?: (?:cho|giup|gium|dum) " + PERSON + ")?(?: nghe)?|nghe) "
            + "(?:(?:mot (?:chut|it|bai|vai bai)|vai bai|it) )?(?:nhac gi nghe|bai gi nghe|bai hat|nhac)"
            + "(?: (?:de |khi )?([a-z -]{1,32}?))??(?: (?:tren|o) " + SITE + ")?");
    private static final Pattern MUSIC_EN = Pattern.compile(
            "(?:i(?:['’]d like| would like| want) to (?:listen to|hear)|play|find|put on|search for)(?: me)?(?: some)? "
            + "(?:([a-z -]{1,24}) )?music(?: on youtube)?");

    private static final String ASK = "(?:(?:cho " + PERSON + " (?:hoi|biet)|noi cho " + PERSON
            + " biet|xem|kiem tra|tell me|check) )?";
    private static final Pattern TIME = Pattern.compile(
            "(?:" + ASK + "|" + PERSON + " (?:hoi|biet) |noi cho " + PERSON + " hoi )"
            + "(?:(?:bay gio |gio |hien tai )?(?:la )?may gio(?: roi)?(?: vay| the| a)?"
            + "|(?:what time (?:is it|it is)|the time)(?: right now| now)?)");
    private static final Pattern DATE = Pattern.compile(ASK
            + "(?:(?:hom nay|nay|bua nay) (?:la )?(?:thu may|ngay may|ngay bao nhieu)(?: roi| vay| the| a)?"
            + "|ngay hom nay|what day (?:is it|it is)(?: today)?|today['’]s date)");
    private static final Pattern BATTERY = Pattern.compile(
            ASK + "(?:pin(?: (?:dien thoai|may))?(?: cua " + PERSON + ")?(?: bay gio| gio| hien tai)?"
            + "(?: dang)?(?: con| la)? (?:bao nhieu|may|(?:bao )?nhiu)(?: phan tram| %)?(?: roi| vay| the| a)?"
            + "|(?:may|dien thoai)(?: cua " + PERSON + ")?(?: gio)? con (?:bao nhieu|may)"
            + "(?: phan tram| %)? pin(?: roi| vay)?"
            + "|(?:muc |phan tram )?pin(?: cua " + PERSON + ")?(?: hien tai)?(?: dang)? con (?:lai )?(?:bao nhieu|may)(?: phan tram)?"
            + "|how much (?:battery|charge)(?: is left(?: on my phone)?| do i have(?: left)?)"
            + "|(?:what(?: is|['’]s) )?(?:my |the )?(?:phone )?battery (?:level|percentage|status)(?: now)?)");
    private static final Pattern VOLUME = Pattern.compile(
            ASK + "(?:(?:am luong|tieng loa|muc am luong)(?: may| dien thoai)?"
            + "(?: hien tai| bay gio| gio)?(?: dang)?(?: la| o muc)? (?:bao nhieu|may)"
            + "(?: phan tram| %)?(?: roi| vay| the)?"
            + "|(?:what(?: is|['’]s) )?(?:my |the )?(?:current )?(?:media )?volume(?: level)?(?: now)?)");

    private static final Pattern LOWER_VOLUME = Pattern.compile(
            "(?:giam (?:tieng|am luong)(?: xuong)? (?:mot )?(?:xiu|chut|ti)|(?:turn |bring )?(?:the )?volume down a (?:bit|little))");

    private static final Pattern RAISE_VOLUME = Pattern.compile(
            "(?:tang (?:tieng|am luong)(?: len)? (?:mot )?(?:xiu|chut|ti)|(?:turn |bring )?(?:the )?volume up a (?:bit|little))");

    private static final Pattern BATTERY_SHORT = Pattern.compile(
            "(?:xem |kiem tra )?(?:pin may|may con may phan tram|pin con may %|may con bao nhieu pin vay|pin con nhieu khong|pin may con nhieu khong)");

    private static final Pattern VOLUME_SHORT = Pattern.compile(
            "(?:loa dang o muc nao|am luong may|muc am luong|tieng loa|am luong dang o muc nao)");
    private static final Pattern STATUS = Pattern.compile(
            "(?:(?:xem|coi|kiem tra|doc)(?: (?:ho|giup|dum|gium) " + PERSON + ")?"
            + "|cho " + PERSON + " (?:xem|biet|coi)) (?:thu )?"
            + "(?:muc |phan tram )?(pin(?: may| dien thoai)?|am luong|tieng loa|gio|ngay thang)(?: hien tai| bay gio)?");

    private static final Pattern HINT_ADDRESS = Pattern.compile("^(?:oi|ban oi|cau oi|please)[, ]+");

    // Only CommandSession's fresh-request branch consumes this result. A hint never gets
    // rewritten into a command or a search, even when the reply includes a voice example.
    static ContextHint suggestion(String phrase) {
        if (phrase == null || phrase.length() > 160) return null;
        String raw = CommandParser.command(phrase);
        String folded = HINT_ADDRESS.matcher(CommandParser.foldAccents(raw)).replaceFirst("");
        var hint = ContextHint.match(raw, END.matcher(folded).replaceFirst(""));
        return hint == null || SensitiveData.privateQuery(phrase) ? null : hint;
    }

    static String rewrite(String phrase) {
        if (phrase == null || phrase.length() > 500) return phrase;
        String raw = CommandParser.command(phrase);
        // Keep route requests out of the generic app-opening path, even for an invalid destination.
        String command = CommandParser.foldAccents(raw.replaceFirst(",? nhé$", ""));
        if (command.contains("mo ") && MapRequest.destination(phrase) != null) return phrase;
        String local = SpokenQuestions.match(command);
        if (local != null) return local;
        // A request like “mở đèn pin giúp mình” names a device action, not an app.
        // Resolve only complete requests. The normal torch confirmation still applies.
        if (LIGHT_REQUEST.matcher(command).matches())
            return "bật đèn pin";
        String action = SpokenActions.match(raw, phrase.indexOf('?') >= 0);
        if (action != null) return action.equals(raw) ? phrase : action;
        command = COURTESY.matcher(command).replaceFirst("");
        command = END.matcher(command).replaceFirst("");
        var status = STATUS.matcher(command);
        if (status.matches()) return switch (status.group(1)) {
            case "gio" -> "mấy giờ rồi";
            case "ngay thang" -> "hôm nay là thứ mấy";
            case "tieng loa", "am luong" -> "âm lượng hiện tại";
            default -> "pin còn bao nhiêu";
        };
        if (LOWER_VOLUME.matcher(command).matches())
            return "giảm âm lượng";
        if (RAISE_VOLUME.matcher(command).matches())
            return "tăng âm lượng";
        if (BATTERY_SHORT.matcher(command).matches())
            return "pin còn bao nhiêu";
        if (VOLUME_SHORT.matcher(command).matches())
            return "âm lượng hiện tại";
        if (TIME.matcher(command).matches())
            return "mấy giờ rồi";
        if (DATE.matcher(command).matches())
            return "hôm nay là thứ mấy";
        if (BATTERY.matcher(command).matches()) return "pin còn bao nhiêu";
        if (VOLUME.matcher(command).matches()) return "âm lượng hiện tại";
        switch (command) {
            case "xem gio", "xem giup minh may gio roi", "dong ho chi may gio", "gio hien tai",
                    "bay gio la bao nhieu gio", "gio la bao nhieu", "may gio roi ta":
                return "mấy giờ rồi";
            case "ngay thang hom nay", "hom nay la ngay may thang may", "ngay hom nay la ngay bao nhieu":
                return "hôm nay là thứ mấy";
            case "ban giup duoc gi", "huong dan cach dung", "co nhung lenh nao":
                return "trợ giúp";
        }

        var music = MUSIC.matcher(command);
        if (!music.matches()) {
            music = MUSIC_EN.matcher(command);
            if (!music.matches()) return AppNames.polite(phrase);
        }
        String style = music.group(1);
        if (style == null) return "tìm video nhạc trên YouTube";
        String query = switch (style) {
            case "chill", "chill chill", "chill out", "chillout" -> "nhạc chill";
            case "thu gian", "thu gian dau oc", "relaxing", "relax", "calming" -> "nhạc thư giãn";
            case "nhe", "nhe nhang", "em diu", "soft" -> "nhạc nhẹ";
            case "tap trung", "lam viec", "tap trung lam viec", "focus" -> "nhạc tập trung làm việc";
            case "hoc", "hoc bai", "tap trung hoc bai", "study" -> "nhạc học bài";
            case "khong loi", "instrumental" -> "nhạc không lời";
            case "ngu", "de ngu", "ngu ngon", "sleep" -> "nhạc ngủ ngon";
            case "soi dong", "vui ve", "upbeat" -> "nhạc sôi động";
            case "lofi", "lo fi", "lo-fi" -> "nhạc lofi";
            case "tre", "viet tre" -> "nhạc trẻ";
            case "viet", "viet nam", "vietnamese" -> "nhạc Việt";
            case "co dien", "classical" -> "nhạc cổ điển";
            case "tap gym", "tap the duc", "workout" -> "nhạc tập gym";
            case "thien", "meditation" -> "nhạc thiền";
            case "jazz", "piano", "acoustic", "bolero", "pop", "rock", "edm", "rap", "indie" -> "nhạc " + style;
            default -> null;
        };
        return query == null ? phrase : "tìm video " + query + " trên YouTube";
    }
}

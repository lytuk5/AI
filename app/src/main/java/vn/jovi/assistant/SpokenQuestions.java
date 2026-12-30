package vn.jovi.assistant;

import java.util.regex.Pattern;

/**
 * Local questions, including common regional words and short hesitations in speech.
 * Never pass the cleaned fragment to an action, a search or a dictation handler.
 * A request must match one complete question. No ambient or personal data is used.
 */
final class SpokenQuestions {
    private SpokenQuestions() {}

    private static final String ME = "(?:minh|toi|tao|tui|to|em|anh|chi|con|tau)";
    private static final String HOW_MUCH = "(?:bao nhieu|bao nhiu|nhieu|nhiu|may)";
    private static final String PERCENT = "(?: ?%| phan tram)";
    private static final String PHONE = "(?:dien thoai|may)(?: (?:cua )?" + ME + "| nay| ni)?";
    private static final String NOW = "(?:bay gio|gio|gio ni|bay gio day|bay gio ni|gio nay|gio nay day|luc nay|hien gio|hien tai)";
    private static final String TODAY = "(?:hom nay|hom ni|bua nay|bua ni|ngay ni|ngay hom nay|nay)";
    // The recognizer can interleave a pause comma, an address and an explicit request.
    private static final Pattern LEAD = Pattern.compile(
            "^(?:(?:oi|a|u|um|uh|hey|well|e|o)[, ]+)?"
            + "(?:(?:ban oi|ban co the|cau co the|co the|lam on|vui long|hay|giup " + ME + "|please"
            + "|would you mind|(?:can|could|would) you(?: please)?)[, ]+)?"
            + "(?:(?:(?:ban |cau )?cho " + ME + " (?:hoi(?: chut| ti| xiu)?|biet|xem|coi)|noi " + ME + " nghe|noi cho " + ME + " (?:biet|nghe)"
            + "|(?:ban |cau )?(?:xem|coi|kiem tra)(?: (?:thu|ho|dum|gium|giup))?(?: " + ME + ")?(?: xem| coi)?"
            + "|(?:tell|show|give) me|(?:telling|showing) me|check(?:ing)?)[, ]+)?");
    private static final Pattern TAIL = Pattern.compile(
            "(?:,? roi)?(?:,? (?:vay|zay|the|vay ta|vay ha|vay hen|vay troi|roi ta|ta|nhi|ha|na|nghen|rua he|rua ta|day|a|ri|rua|he|hen|nhe|nha|nho|vay nhi|do|the nhi|vay a))?"
            + "(?:,? (?:giup|ho|dum|gium|cho) " + ME + ")?"
            + "(?:,? (?:di|coi|voi|voi nha|nhe|nha|a|duoc khong|duoc hong|duoc khong a|please|for me))?$");
    private static final Pattern TIME = Pattern.compile(
            "(?:" + NOW + " )?(?:la |duoc )?(?:may gio|may gio dong ho|bao nhieu gio)(?: may(?: phut)?)?"
            + "|(?:what(?: is|['’]s) (?:the )?(?:current |local )?time|what time (?:is it|it is)|(?:the )?(?:current|local) time|do you (?:know|have) the time)(?: (?:right )?now| here)?");
    private static final Pattern DATE = Pattern.compile(
            "(?:" + TODAY + " )?(?:la )?(?:thu (?:may|chi|gi)|ngay (?:may|bao nhieu|bao nhiu|nhieu|nhiu|mo|chi|gi)|ngay may thang may)"
            + "(?: " + TODAY + ")?"
            + "|(?:what(?: is|['’]s) (?:the date|today['’]s date|the day today)|what (?:day(?: of the week)?|date) (?:is it|it is|is today)|the date|today['’]s date)(?: today)?");
    private static final Pattern BATTERY = Pattern.compile(
            "(?:" + NOW + " )?(?:(?:muc |luong |phan tram |dung luong )?pin(?: " + PHONE + "| (?:cua )?" + ME + ")?"
            + "(?: " + NOW + ")?(?: dang)?(?: con(?: lai| duoc)?| o muc| la)? " + HOW_MUCH + PERCENT + "?(?: pin)?"
            + "|(?:" + PHONE + " )?(?:" + NOW + " )?(?:dang )?con(?: lai| duoc)? " + HOW_MUCH + PERCENT + "? pin"
            + "|" + PHONE + " (?:dang )?con(?: lai| duoc)? " + HOW_MUCH + PERCENT + ")"
            + "|(?:how much (?:battery(?: power)?|charge) (?:is (?:there |still )?left(?: on (?:my|the) phone)?|(?:does my phone|do i) (?:still )?have(?: left)?|is remaining)"
            + "|(?:what(?: is|['’]s) )?(?:my |the )?(?:phone['’]s |phone )?battery (?:level|percentage|status|remaining)"
            + "|what (?:percentage|percent) (?:is (?:my |the )?battery (?:at|on)|of (?:my )?battery is left))(?: (?:right )?now)?");
    private static final Pattern VOLUME = Pattern.compile(
            "(?:" + NOW + " )?(?:muc )?(?:am luong|tieng loa|tieng may|loa)(?: " + PHONE + ")?"
            + "(?: " + NOW + ")?(?: dang)?(?: de| bat| mo| chinh)?(?: la| o| tai)?(?: muc)? (?:"
            + HOW_MUCH + PERCENT + "?|nao)"
            + "|(?:how loud is (?:my|the) (?:phone|speaker)|what (?:level )?is (?:my |the )?(?:media )?volume (?:at|set to|on)"
            + "|(?:what(?: is|['’]s) )?(?:my |the )?(?:current )?(?:media )?volume(?: level)?)(?: (?:right )?now)?");
    private static final Pattern HELP = Pattern.compile(
            "(?:(?:ban|cau|may|em) )?(?:co the )?(?:lam duoc (?:nhung )?(?:gi|chi)|giup (?:duoc )?"
            + ME + " (?:duoc )?(?:nhung )?(?:gi|chi)|co (?:nhung )?(?:tinh nang|chuc nang|lenh) (?:nao|gi|chi))"
            + "|(?:what (?:can you (?:do(?: for me)?|help (?:me )?with)|commands (?:can i use|do you know))|(?:your|the available) commands|help me get started)");
    private static final Pattern INTRO = Pattern.compile(
            "(?:ban|cau|em|may) (?:ten (?:la )?(?:gi|chi)|la ai)|ten (?:cua )?(?:ban|cau|em) (?:la )?(?:gi|chi)"
            + "|(?:what (?:can|should|do) i call you|your name|who are you|what(?: is|['’]s) your name)");

    static String match(String folded) {
        if (folded.length() > 160) return null;
        String question = TAIL.matcher(LEAD.matcher(folded).replaceFirst("")).replaceFirst("");
        if (TIME.matcher(question).matches()) return "mấy giờ rồi";
        if (DATE.matcher(question).matches()) return "hôm nay là thứ mấy";
        if (BATTERY.matcher(question).matches()) return "pin còn bao nhiêu";
        if (VOLUME.matcher(question).matches()) return "âm lượng hiện tại";
        if (HELP.matcher(question).matches()) return "trợ giúp";
        if (INTRO.matcher(question).matches()) return "bạn là ai";
        return null;
    }
}

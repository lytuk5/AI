package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Parse only public city forecasts. No approximate matches or device location. */
final class WeatherPhrase {
    private WeatherPhrase() {}

    private static final String CONDITION = "(?:mua|nong|lanh|ret|nang|mat)";
    private static final String EN_CONDITION = "(?:rain(?:ing|y)?|hot|cold|warm|sunny)";
    private static final Pattern GENERAL = Pattern.compile(
            "\\b(?:tai sao|vi sao|giai thich|la gi|nghia la|co nghia|khai niem|khi hau|tieng anh"
            + "|nhiet do (?:cua )?(?:soi|nong chay|dong dac|co the|nuoc|pin|may|dien thoai|mat troi)"
            + "|thoi tiet (?:khac|anh huong|trong van hoc)|nhiet ke|than nhiet|boiling|freezing point"
            + "|(?:body|my|water|room|cpu|battery|phone) temperature|temperature of (?:the )?(?:sun|water|earth)|cpu|gpu"
            + "|climate|stock|sales|financial|economic|prices?|why|how (?:do|does|to)|means?|definition"
            + "|ung dung thoi tiet|weather (?:app|station|forecasting|patterns)|in english)\\b"
            + "|^(?:dich|viet|phan tich|so sanh|cach|lam the nao|translate|write|explain|compare|describe)\\b"
            + "|^what(?: is|['’]s) (?:weather|temperature|a forecast)$|^thoi tiet la nhu the nao$");
    private static final Pattern VI = Pattern.compile(
            "\\b(?:thoi tiet|nhiet do|may do|bao nhieu do|kha nang mua|xac suat mua"
            + "|(?<!da )" + CONDITION + " (?:khong|o .+ khong|tai .+ khong)"
            + "|(?:troi |co )" + CONDITION + " (?:vao |o |tai |ngay |hom |mai\\b)|troi co mua)\\b");
    private static final Pattern EN = Pattern.compile(
            "\\b(?:weather|forecast|temperature|chance of rain|will it rain|is it raining"
            + "|(?:will it be|is it|going to be|is it going to) " + EN_CONDITION
            + "|how (?:hot|cold|warm) (?:is|will)|rain (?:today|tomorrow|in))\\b");
    private static final Pattern OTHER_MEANING = Pattern.compile("\\b(?:máy đo|mua|nặng|mất|mắt|mặt)\\b");

    static boolean matches(String text) {
        String raw = CommandParser.command(text);
        String s = CommandParser.foldAccents(raw);
        if (GENERAL.matcher(s).find() || nonWeatherWord(raw, s)) return false;
        return VI.matcher(s).find() || EN.matcher(s).find();
    }

    static boolean nonWeatherWord(String raw, String folded) {
        return !raw.equals(folded) && OTHER_MEANING.matcher(raw).find();
    }

    static boolean english(String folded) {
        return EN.matcher(folded).find() || folded.matches(".*\\b(?:today|tomorrow|now|how about|what about|and)\\b.*");
    }

    private static final String VI_QUERY = "(?:du bao )?thoi tiet|nhiet do|(?:may|bao nhieu) do(?: c)?"
            + "|(?:xac suat|kha nang) mua|(?:troi |(?:troi )?(?:(?:se )?co |dang |se ))" + CONDITION;
    private static final String EN_QUERY = "(?:the )?(?:weather(?: forecast)?|forecast|temperature|chance of rain)"
            + "|(?:will it |is it (?:going to )?)(?:be )?" + EN_CONDITION
            + "|how (?:hot|cold|warm) (?:is it|will it be)|rain";
    // Consume only complete phrases at the edges. Never discard an unparsed tail
    // (e.g. a second city, address or command) after finding a plausible name.
    private static final Pattern LEAD = Pattern.compile(
            "^(?:cho (?:toi|minh) (?:hoi|biet|xem)|(?:xem|kiem tra|tra cuu)(?: giup (?:toi|minh))?"
            + "|vui long|lam on|hay|lieu|oi|bay gio|hien tai|luc nay|"
            + VI_QUERY + "|(?:troi|" + CONDITION + ")(?= o | tai )|o|tai|cua|khu vuc|thanh pho|tp\\.?|tinh"
            + "|(?:can|could|would) you|please|tell me|check|what(?: is|['’]s| will)?|how(?: is|['’]s)"
            + "|right now|now|(?:the )?current|" + EN_QUERY + "|(?:is )?like|(?:going to )?be like|be(?= in )|in|for|at)(?:,? +|$)");
    private static final Pattern END = Pattern.compile(
            "(?:^|,? +)(?:(?:la )?(?:nhu the nao|the nao|ra sao|bao nhieu(?: do(?: c)?)?|may do(?: c)?)"
            + "|thi sao|duoc khong|(?:" + VI_QUERY + "|" + CONDITION + ") khong|khong|vay|nhi|nhe|a|giup (?:minh|toi)|cho (?:minh|toi)"
            + "|bay gio|hien tai|luc nay|" + VI_QUERY
            + "|right now|now|please|be like|like|be|" + EN_QUERY + ")$");
    private static final Pattern NOT_CITY = Pattern.compile(
            "\\b(?:va|hay|hoac|voi|and|or|vs|o|tai|in|for|at|dau|day|do|nay|hom|ngay|vao|gio"
            + "|thoi tiet|nhiet do|troi|khong|the nao|bao nhieu|nhu|thi sao|cho toi|cho minh|toi"
            + "|nha minh|dia chi|vi tri|dang o|hien tai|khu vuc|gan|noi minh|minh dang"
            + "|home|around|here|near|nearby|there|where|what|how|like|is|it|weather|forecast|temperature"
            + "|outside|this area|local area|my (?:place|city|location|town|area|street|country|neighborhood|office|work)"
            + "|goi|nhan tin|gui|nhap|dat bao thuc|hen gio|call|text|send|open|turn on|turn off)\\b");
    private static final Pattern CITY = Pattern.compile("[\\p{L}][\\p{L}.'’\\-]*(?: [\\p{L}][\\p{L}.'’\\-]*){0,5}");

    static String city(String query) {
        String s = CommandParser.foldAccents(query);
        if (s.length() != query.length()) return "";
        int from = 0, to = s.length();
        var lead = LEAD.matcher(s);
        var end = END.matcher(s);
        while (from < to && lead.region(from, to).find()) from = lead.end();
        while (from < to && end.region(from, to).find()) to = end.start();
        if (to - from < 2 || to - from > 60) return "";
        String name = query.substring(from, to);
        String key = s.substring(from, to);
        String recognized = SpokenLocation.city(key);
        if (recognized != null) return recognized;
        if (key.matches("tp\\.?|city|thanh pho|my|con|vay|the|co|la|se|may|khu vuc|troi|nay|me|nha|work|local")) return "";
        if (!CITY.matcher(name).matches() || NOT_CITY.matcher(key).find()
                || SensitiveData.privateQuery(name)) return "";
        return name;
    }
}

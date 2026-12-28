package vn.jovi.assistant;

import java.util.regex.Pattern;

final class MapRequest {
    private static final String ME = "(?:toi|minh|tui|tao|em|anh|chi|to)";
    private static final String FOR_ME = "(?:cho|giup|dum|gium) " + ME;
    private static final Pattern ROUTE = Pattern.compile(
            "^(?:oi[, ]+)?(?:(?:hay|vui long|lam on|ban(?: co the)?|co the|giup " + ME
                    + "|please|(?:can|could|would) you(?: please)?)[, ]+)?"
                    + "(?:(?:mo (?:ban do|google maps?)[, ]+)?"
                    + "(?:(?:chi|dan|tim)(?: " + FOR_ME + ")? duong(?: " + FOR_ME + ")?(?: di)?"
                    + "|lai xe|(?:dan|dua) " + ME + "(?: di)?) (?:den|toi) "
                    + "|(?:navigate|drive|take me|directions|get(?: me)? directions|show(?: me)? directions) to "
                    + "|how (?:do|can) i get to )");
    // Locate the suffix on the accent-folded text. Keep the actual destination in its original script.
    private static final Pattern END = Pattern.compile(
            "(?:,? (?:tren google maps?|(?:in|on) google maps))?"
                    + "(?:,? (?:" + FOR_ME + "|for me))?(?:,? (?:duoc khong|please))?$");
    private static final Pattern PLACE = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{M}\\p{N} .,/'’()-]{0,119}");
    private static final Pattern SEQUENCE = Pattern.compile("\\b(?:roi|sau do|va|then|and|cancel|huy bo|khong phai|dung mo|dung di|not|instead|stop)\\b");

    static boolean safe(String place) {
        return place != null && PLACE.matcher(place).matches() && !SensitiveData.privateQuery(place)
                && !SEQUENCE.matcher(CommandParser.foldAccents(place.toLowerCase(java.util.Locale.ROOT))).find();
    }

    static String destination(String phrase) {
        // Do not drop place names such as “Bản Voi” just because the last word looks like “với”.
        String original = CommandParser.command(phrase).replaceFirst(",? (?:nhé|nhe|với|giùm|nha nhé)$", "");
        String folded = CommandParser.foldAccents(original);
        var prefix = ROUTE.matcher(folded);
        if (!prefix.find()) return null;
        if (original.length() != folded.length() || SensitiveData.privateQuery(original)) return "";
        var end = END.matcher(folded).region(prefix.end() - 1, folded.length());
        if (!end.find() || end.start() <= prefix.end()) return "";
        String place = original.substring(prefix.end(), end.start()).trim();
        return safe(place) ? place : "";
    }
}

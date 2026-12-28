package vn.jovi.assistant;

import java.util.HashSet;
import java.util.Set;

/** On-device nearest example using word and character features. Only fills the editor. */
final class LocalSuggestion {
    private record Example(String intent, Set<String> features) {
        Example(String intent, String phrase) { this(intent, vector(phrase)); }
    }

    private static final Example[] EXAMPLES = {
        new Example("BATTERY", "pin may con nhieu khong"),
        new Example("BATTERY", "may con bao nhieu pin"),
        new Example("BATTERY", "pin con bao nhieu phan tram"),
        new Example("BATTERY", "kiem tra tinh trang pin dien thoai"),
        new Example("BATTERY", "how much charge is left"),
        new Example("VOLUME", "loa dang o muc nao"),
        new Example("VOLUME", "am luong dang o muc nao"),
        new Example("VOLUME", "kiem tra am luong loa"),
        new Example("VOLUME", "what is my volume"),
        new Example("TIME", "bay gio la may gio"),
        new Example("TIME", "may gio roi"),
        new Example("TIME", "what time is it"),
        new Example("DATE", "hom nay ngay may"),
        new Example("DATE", "hom nay thu may"),
        new Example("DATE", "what day is today"),
        new Example("HELP", "ban co the lam gi"),
        new Example("HELP", "huong dan su dung jovi"),
        new Example("HELP", "what can you do"),
        new Example("MUSIC_CHILL", "muon nghe nhac chill"),
        new Example("MUSIC_CHILL", "nhac nhe de thu gian"),
        new Example("MUSIC_CHILL", "play relaxing music"),
        new Example("MUSIC_FOCUS", "nhac giup tap trung hoc bai"),
        new Example("MUSIC_FOCUS", "nhac de tap trung lam viec"),
        new Example("MUSIC_FOCUS", "music for studying")
    };

    private static Set<String> vector(String text) {
        var features = new HashSet<String>();
        for (String word : CommandParser.foldAccents(CommandParser.command(text)).split("[^a-z]+")) {
            if (word.isEmpty() || word.matches("toi|minh|tao|tui|nhe|voi|oi|please")) continue;
            features.add(word);
            String pad = "^" + word + "$";
            for (int i = 0; i + 3 <= pad.length(); i++) features.add("#" + pad.substring(i, i + 3));
        }
        return features;
    }

    static String match(String text, boolean vi) {
        if (text == null || SensitiveData.privateQuery(text)) return null;
        String folded = CommandParser.foldAccents(CommandParser.command(text));
        if (folded.matches(".*\\b(?:hoac|or|khong muon|dung co|khong can|dung|cancel|huy)\\b.*")
                || (folded.contains("pin") && folded.contains("am luong"))) return null;
        if (text.length() <= 160) {
            String request = AppNames.polite(text);
            if (CommandSession.simpleLaunch(request)) {
                String name = AppNames.alias(AppCommands.label(request));
                if (!name.isEmpty()) return (vi ? "Mở " : "Open ") + name;
            }
        }
        if (!IntentSuggestion.allowed(text)) return null;
        var input = vector(text);
        if (input.size() < 5) return null;
        String best = null;
        double high = 0, second = 0;
        for (var example : EXAMPLES) {
            int intersection = 0;
            for (var feature : example.features) if (input.contains(feature)) intersection++;
            double score = 2.0 * intersection / (input.size() + example.features.size());
            if (score > high) {
                if (!example.intent.equals(best)) second = high;
                high = score;
                best = example.intent;
            } else if (!example.intent.equals(best)) second = Math.max(second, score);
        }
        return high >= 0.56 && high - second >= 0.10 ? IntentSuggestion.command(best, vi) : null;
    }
}

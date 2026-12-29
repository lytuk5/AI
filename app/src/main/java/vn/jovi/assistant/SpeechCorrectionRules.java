package vn.jovi.assistant;

import java.util.Map;
import java.util.regex.Pattern;

/**
 * Only an explicitly approved whole utterance may select a local read-only answer.
 * Never substitute tokens inside a sentence, execute saved text, or learn dictation.
 */
final class SpeechCorrectionRules {
    private SpeechCorrectionRules() {}

    static final int LIMIT = 32;
    static final int MAX_LENGTH = 96;
    static final String ENABLED = "_enabled";

    enum Topic {
        BATTERY, VOLUME, TIME, DATE;

        String command(boolean vi) {
            return IntentSuggestion.command(name(), vi);
        }
    }

    // Accept a small vocabulary of local questions and common recognition mistakes.
    // Accents are folded only to check eligibility. The saved key retains every accent.
    private static final Pattern WORD = Pattern.compile(
            "a|oi|ban|co|the|cho|minh|toi|tui|tao|em|cau|hoi|biet|xem|coi|giup|ho|gium|dum|kiem|tra"
            + "|bay|gio|giay|do|luc|nay|hien|tai|dang|la|may|moi|phut|roi|vay|nhi|ha|ta|nhe|nha|voi"
            + "|hom|hon|bua|ni|thu|tu|ngay|thang|gi|chi|nao|pin|tin|bin|phin|bien|dien|thoai|cua"
            + "|con|duoc|lai|bao|nhieu|nhiu|phan|tram|trang|muc|am|an|luong|long|loa|tieng|o"
            + "|what|what's|is|it|the|my|today|day|date|time|current|now|how|much|battery|batteries"
            + "|batter|level|charge|phone|volume|media|percent|percentage|left|please|tell|me|check");
    private static final Pattern QUESTION = Pattern.compile(
            "\\b(?:may|bao|nhieu|nhiu|nao|chi|gi|kiem tra|xem|coi|muc|hien tai|what|how|check|level|current)\\b");
    private static final Pattern SUBJECT = Pattern.compile(
            "\\b(?:pin|tin|bin|phin|bien|phan tram|luong|loa|am long|gio|hom|hon nay|bua|ngay|thu"
            + "|day|date|time|today|battery|batter|batteries|charge|volume)\\b");
    private static final Pattern LETTERS = Pattern.compile("[\\p{L}' ]+");
    private static final Pattern NEXT_QUESTION = Pattern.compile(
            "\\broi (?:con|may|kiem tra|xem|cho|hoi|hom|ngay|pin|tin|am|bay gio|bao nhieu)\\b");

    static String key(String heard) {
        if (heard == null || heard.length() > MAX_LENGTH || SensitiveData.privateQuery(heard)) return null;
        String key = CommandParser.command(heard);
        if (!key.contains(" ") || !LETTERS.matcher(key).matches() || CommandParser.isCancel(key)) return null;
        String folded = CommandParser.foldAccents(key);
        if (!QUESTION.matcher(folded).find() || !SUBJECT.matcher(folded).find()
                || NEXT_QUESTION.matcher(folded).find()) return null;
        for (String word : folded.split(" ")) {
            if (!WORD.matcher(word).matches()) return null;
        }
        return key;
    }

    static Topic topic(String correction) {
        if (correction == null || correction.length() > MAX_LENGTH || SensitiveData.privateQuery(correction)) return null;
        String folded = CommandParser.foldAccents(CommandParser.command(correction));
        String match = SpokenQuestions.match(folded);
        for (Topic topic : Topic.values()) {
            String vi = CommandParser.command(topic.command(true));
            if (vi.equals(match) || folded.equals(CommandParser.foldAccents(vi))
                    || folded.equals(CommandParser.command(topic.command(false)))) return topic;
        }
        return null;
    }

    static Topic change(String heard, String correction) {
        String source = key(heard);
        if (source == null || source.equals(CommandParser.command(correction))) return null;
        return topic(correction);
    }

    // Values in preferences are treated as untrusted. The speaker must be able to
    // reproduce the complete, still eligible key. Only the fixed topics are returned.
    static Topic lookup(Map<String, ?> prefs, String heard) {
        if (!Boolean.TRUE.equals(prefs.get(ENABLED))) return null;
        String source = key(heard);
        if (source == null) return null;
        Object stored = prefs.get(source);
        for (Topic topic : Topic.values()) {
            if (topic.name().equals(stored)) return topic;
        }
        return null;
    }

    static String resolve(Map<String, ?> prefs, String heard, boolean vi) {
        Topic topic = lookup(prefs, heard);
        return topic == null ? heard : topic.command(vi);
    }

    static boolean canSave(Map<String, ?> prefs, String source) {
        return Boolean.TRUE.equals(prefs.get(ENABLED)) && source != null && source.equals(key(source))
                && (prefs.containsKey(source) || prefs.size() - 1 < LIMIT);
    }
}

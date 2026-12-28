package vn.jovi.assistant;

import java.util.Locale;
import java.util.regex.Pattern;

/** Literal, in-memory search only. Keep punctuation and never parse a query as a command. */
final class PlannerFilter {
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Z}]+");
    private final String phrase;
    private final boolean unfinished;

    PlannerFilter(String query, boolean unfinished) {
        this.phrase = normalize(query);
        this.unfinished = unfinished;
    }

    boolean matches(String body, boolean done) {
        return !(unfinished && done) && (phrase.isEmpty() || normalize(body).contains(phrase));
    }

    private static String normalize(String value) {
        String folded = CommandParser.foldAccents(value.toLowerCase(Locale.ROOT));
        return SPACE.matcher(folded).replaceAll(" ").trim();
    }
}

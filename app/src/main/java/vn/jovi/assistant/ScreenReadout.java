package vn.jovi.assistant;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Locale;
import java.util.regex.Pattern;

/** A single confirmed read. Validate all labels before removing duplicates or taking an excerpt. */
final class ScreenReadout {
    static final int LIMIT = 900;
    private static final Pattern SPACE = Pattern.compile("[\\p{Z}\\s]+");
    private record Label(int top, int left, String text) {}
    private final ArrayList<Label> labels = new ArrayList<>();
    private boolean overflow;
    private final StringBuilder raw = new StringBuilder();

    boolean add(int top, int left, CharSequence text, CharSequence description, boolean summarize) {
        String line = text == null ? "" : text.toString().trim();
        if (line.isEmpty() && !summarize && description != null) line = description.toString().trim();
        if (line.isEmpty()) return true;
        if (line.length() + (raw.length() == 0 ? 0 : 1) > 8192 - raw.length()) {
            overflow = true;
            return false;
        }
        if (raw.length() > 0) raw.append('\n');
        raw.append(line);
        labels.add(new Label(top, left, Normalizer.normalize(line, Normalizer.Form.NFC)));
        return true;
    }

    // null indicates a protected or incomplete page, "" an empty page.
    String extract(boolean summarize, boolean vi) {
        if (overflow || ScreenSafety.sensitiveText(raw)) return null;
        labels.sort(Comparator.comparingInt(Label::top).thenComparingInt(Label::left));
        var ordered = new StringBuilder();
        for (var label : labels) {
            if (ordered.length() > 0) ordered.append('\n');
            ordered.append(label.text());
        }
        if (ScreenSafety.sensitiveText(ordered)) return null;
        if (summarize) {
            var summary = new ScreenSummary();
            return summary.add(ordered) ? summary.extract(vi) : null;
        }
        var spoken = new StringBuilder();
        var seen = new HashSet<String>();
        for (var label : labels) {
            String line = SPACE.matcher(label.text()).replaceAll(" ").trim();
            if (line.isEmpty() || !seen.add(line.toLowerCase(Locale.ROOT))) continue;
            if (spoken.length() > 0) {
                if (".?!…:;".indexOf(spoken.charAt(spoken.length() - 1)) < 0) spoken.append('.');
                spoken.append(' ');
            }
            spoken.append(line);
        }
        if (ScreenSafety.sensitiveText(spoken)) return null;
        if (spoken.length() <= LIMIT) return spoken.toString();
        int end = spoken.lastIndexOf(" ", LIMIT - 1);
        if (end < LIMIT / 2) {
            end = LIMIT - 1;
            if (Character.isHighSurrogate(spoken.charAt(end - 1))) end--;
        }
        return spoken.substring(0, end).trim() + "…";
    }
}

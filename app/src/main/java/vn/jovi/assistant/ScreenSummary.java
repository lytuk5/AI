package vn.jovi.assistant;

import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** One confirmed read. No page text is retained across commands or used as an instruction. */
final class ScreenSummary {
    private static final int INPUT_LIMIT = 8192;
    private static final int OUTPUT_LIMIT = 460;
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}]+");
    private static final Pattern NOISE = Pattern.compile(
            "(?iu)https?://|www\\.|^(?:đăng nhập|đăng ký|xem thêm|quảng cáo|chia sẻ|sign in|"
                    + "subscribe|read more|accept cookies|advertisement|share this)(?=$|[\\s\\p{P}])");
    private static final Set<String> STOP = new HashSet<>(Arrays.asList(
            "the", "are", "and", "for", "this", "that", "from", "with", "have", "was", "you",
            "các", "những", "trong", "cho", "của", "với", "một", "được", "này", "khi", "trên", "như", "tại"));

    private final StringBuilder text = new StringBuilder();
    private boolean overflow;

    boolean add(CharSequence label) {
        if (label == null || label.length() == 0) return !overflow;
        if (label.length() > INPUT_LIMIT - text.length() - (text.length() == 0 ? 0 : 1)) overflow = true;
        if (overflow) return false;
        if (text.length() > 0) text.append('\n');
        text.append(label);
        return true;
    }

    private record Sentence(int index, String text, Set<String> terms) {
        double score(HashMap<String, Integer> frequency) {
            double repeated = 0;
            for (var term : terms) repeated += Math.min(3, frequency.get(term) - 1);
            return repeated / Math.sqrt(terms.size()) + (index == 0 ? 1.5 : 0);
        }

        boolean similar(Sentence other) {
            int shared = 0;
            for (var term : terms) if (other.terms.contains(term)) shared++;
            return shared * 5 >= Math.max(terms.size(), other.terms.size()) * 4;
        }
    }

    String extract(boolean vi) {
        // Hints and secrets may have been split across adjacent accessibility nodes.
        if (overflow || text.length() == 0 || ScreenSafety.sensitiveText(text)) return "";
        var iterator = BreakIterator.getSentenceInstance(Locale.forLanguageTag(vi ? "vi" : "en"));
        var candidates = new ArrayList<Sentence>();
        var frequency = new HashMap<String, Integer>();
        var seen = new HashSet<String>();
        for (String block : text.toString().split("\\R+")) {
            if (block.length() < 25) continue;
            iterator.setText(block);
            int start = iterator.first();
            for (int end = iterator.next(); end != BreakIterator.DONE; start = end, end = iterator.next()) {
                String line = WebSummary.clean(block.substring(start, end));
                if (line.length() < 25 || line.length() > OUTPUT_LIMIT || line.endsWith("...")
                        || line.endsWith("…") || NOISE.matcher(line.toLowerCase(Locale.ROOT)).find()) continue;
                String key = line.toLowerCase(Locale.ROOT);
                if (!seen.add(key)) continue;
                var terms = new HashSet<String>();
                var words = WORD.matcher(key);
                int count = 0;
                while (words.find()) {
                    count++;
                    String term = words.group();
                    if (term.length() >= 3 && !STOP.contains(term)) terms.add(term);
                }
                if (count < 5 || terms.size() < 2) continue;
                for (var term : terms) frequency.merge(term, 1, Integer::sum);
                candidates.add(new Sentence(candidates.size(), line, terms));
            }
        }

        candidates.sort(Comparator.comparingDouble((Sentence s) -> s.score(frequency)).reversed());
        var selected = new ArrayList<Sentence>();
        int length = 0;
        for (var sentence : candidates) {
            int size = sentence.text.length() + (selected.isEmpty() ? 0 : 1);
            if (length + size > OUTPUT_LIMIT || selected.stream().anyMatch(sentence::similar)) continue;
            selected.add(sentence);
            length += size;
            if (selected.size() == 3) break;
        }
        selected.sort(Comparator.comparingInt(Sentence::index));
        StringBuilder result = new StringBuilder();
        for (var sentence : selected) {
            if (result.length() > 0) result.append('\n');
            result.append(sentence.text);
        }
        return ScreenSafety.sensitiveText(result) ? "" : result.toString();
    }
}

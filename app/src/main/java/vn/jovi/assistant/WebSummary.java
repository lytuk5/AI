package vn.jovi.assistant;

import java.text.BreakIterator;
import java.util.*;
import java.util.regex.Pattern;

/** Extractive summaries retain whole supported sentences and point to the contributing pages. */
final class WebSummary {
    private static String fold(String text) {
        return CommandParser.foldAccents(text.toLowerCase(Locale.ROOT));
    }

    static String clean(String text) {
        return text.replaceAll("[\\p{Cf}\\p{Cc}]+", " ").replaceAll("\\s+", " ").trim();
    }

    static String language(String text, Locale locale) {
        String s = fold(CommandParser.command(text));
        if (s.matches("^(?:what|who|where|why|how|when|which|explain|can|tell|is|do|does|weather|forecast|look|are|will)\\b.*"))
            return "en";
        return !s.equals(CommandParser.command(text)) || locale.getLanguage().equals("vi")
                || s.matches(".*\\b(?:la gi|la ai|o dau|bao nhieu|tai sao|thoi tiet|nhiet do|co mua khong)\\b.*")
                ? "vi" : "en";
    }

    static boolean tomorrow(String text) {
        return WeatherContext.dayIndex(text) == 1;
    }

    static boolean weather(String text) {
        String s = fold(CommandParser.command(text));
        if (s.matches(".*\\b(?:la gi|la nhu the nao|why|tai sao|vi sao|how does|giai thich|what is weather)\\b.*")) return false;
        return s.matches(".*\\b(?:thoi tiet|weather|forecast|co mua khong|will it rain|may do|bao nhieu do)\\b.*")
                || s.matches(".*\\b(?:nhiet do|temperature)\\b.*\\b(?:o|tai|in|hom nay|ngay mai|today|tomorrow)\\b.*");
    }

    static String city(String text) {
        return WeatherContext.forecastCity(text);
    }

    static String extractCity(String text) {
        String where = CommandParser.command(text);
        String s = fold(where);
        if (s.matches(".*\\b(?:hom qua|ngay kia|tuan sau|yesterday|next week|toi dang o|here|near me|o day)\\b.*")) return "";
        var marker = Pattern.compile("\\b(?:o|tai|in|for) ").matcher(s);
        int from = marker.find() ? marker.end() : 0;
        for (int i = 0; i < 5 && from < s.length(); i++) {
            var prefix = Pattern.compile("^(?:du bao thoi tiet|thoi tiet|nhiet do|hom nay|ngay mai|bay gio|"
                    + "weather|forecast|today|tomorrow|hien tai|o|tai|in|for) ").matcher(s.substring(from));
            if (!prefix.find()) break;
            from += prefix.end();
        }
        var suffix = Pattern.compile("(?:^| )(?:thoi tiet|nhiet do|hom nay|ngay mai|bay gio|hien tai|"
                + "troi|co mua|the nao|nhu the nao|ra sao|co nang|co lanh|co nong|may do|bao nhieu do|"
                + "weather|forecast|today|tomorrow|now|right now|will it rain)\\b.*").matcher(s.substring(from));
        int to = suffix.find() ? from + suffix.start() : s.length();
        if (to <= from) return "";
        String city = where.substring(from, to).trim();
        if (fold(city).matches("(?:tp\\.? ?hcm|hcm|sai gon)")) return "Hồ Chí Minh";
        if (fold(city).matches("(?:what is the|what.s the|will it|how is the|how.s the|khong)")) return "";
        return city.matches("[\\p{L} .'-]{2,60}") ? city : "";
    }

    private static final Pattern LEAD = Pattern.compile("^(?:cho (?:toi|minh) biet|giai thich|tra cuu|tra tren mang|"
            + "tai sao|vi sao|sao|ai la|o dau la|the nao la|nhu the nao la|tell me(?: about)?|look up|"
            + "explain|what(?: is|'s| are)|who(?: is|'s| was)|where(?: is|'s)|why (?:is|are|does)|the) ");
    private static final Pattern END = Pattern.compile(" (?:la gi(?: vay)?|la ai|o dau|la o dau|nghia la gi|"
            + "la thanh pho nao|la nuoc nao|nam o dau|co nghia gi|la cai gi|nhu the nao|ra sao|la nhu the nao)$");
    static String terms(String text) {
        String topic = CommandParser.command(text);
        for (int i = 0; i < 3; i++) {
            var lead = LEAD.matcher(fold(topic));
            if (!lead.find()) break;
            topic = topic.substring(lead.end());
        }
        var end = END.matcher(fold(topic));
        if (end.find()) topic = topic.substring(0, end.start());
        String s = fold(topic);
        // Do not use an encyclopaedia as a live news or price feed.
        if (s.matches(".*\\b(?:hom nay|hien tai|moi nhat|ngay mai|bay gio|tin tuc|gia vang|ty gia|"
                + "latest|today|tomorrow|right now|current|breaking news|price now|may gio)\\b.*")) return "";
        return switch (s) {
            case "tri tue nhan tao" -> "trí tuệ nhân tạo";
            case "troi mua", "co mua" -> "mưa";
            case "bau troi co mau xanh", "bau troi mau xanh", "troi xanh" -> "bầu trời có màu xanh";
            case "sky blue" -> "blue sky scattering";
            case "ha noi" -> "Hà Nội";
            case "thu do viet nam", "thu do cua viet nam" -> "thủ đô Việt Nam";
            case "thu do nhat ban", "thu do cua nhat ban" -> "thủ đô Nhật Bản";
            default -> topic.replaceAll("[^\\p{L}\\p{N} ]+", " ").replaceAll("\\s+", " ").trim();
        };
    }

    record Article(int id, int index, String title, String extract) {}
    private record Candidate(Article article, int position, String text, Set<String> words, int score) {}

    private static Set<String> words(String sentence) {
        var tokens = new HashSet<>(Arrays.asList(fold(sentence).split("[^\\p{L}\\p{N}]+")));
        tokens.removeAll(Arrays.asList("", "of", "a", "an", "the", "is", "are", "by", "in", "cua", "la", "va", "co", "o"));
        return tokens;
    }
    private static int overlap(Set<String> a, Set<String> b) {
        int count = 0;
        for (String word : a) if (b.contains(word)) count++;
        return count;
    }

    static String summarize(String terms, String lang, List<Article> articles) {
        Set<String> needed = words(terms);
        if (needed.isEmpty()) return null;
        List<Candidate> ranked = new ArrayList<>();
        int threshold = (int) Math.ceil(needed.size() * 0.75);
        BreakIterator sentences = BreakIterator.getSentenceInstance(Locale.forLanguageTag(lang));
        for (var article : articles) {
            String title = clean(article.title());
            String body = clean(article.extract()).replaceAll("\\[\\d+\\]", "");
            if (title.length() > 120 || body.isEmpty() || body.matches("(?i).*(?:may refer to|có thể chỉ đến|có thể là một trong).*")) continue;
            boolean exact = fold(title).equals(fold(terms));
            int titleMatch = overlap(needed, words(title));
            sentences.setText(body);
            int start = sentences.first(), pos = 0;
            for (int end = sentences.next(); end != BreakIterator.DONE; start = end, end = sentences.next()) {
                String sentence = body.substring(start, end).trim();
                int position = pos++;
                if (sentence.length() < 15 || sentence.length() > 440 || sentence.endsWith("...")
                        || !sentence.endsWith(".") || sentence.contains("http") || sentence.contains("==")) continue;
                String plain = fold(sentence);
                if (plain.startsWith("sau day la ") || plain.startsWith("this is a list of ")) continue;
                // Keep the relation intact, e.g. "capital of France" excludes "capital punishment in France".
                if (terms.startsWith("capital of ") && !plain.contains("capital of ")) continue;
                if (fold(terms).startsWith("thu do ") && !plain.contains("thu do")) continue;
                Set<String> tokens = words(sentence);
                int match = overlap(needed, tokens);
                if (match < threshold && !(exact && position == 0)) continue;
                if (titleMatch == 0 && match < needed.size()) continue;
                int score = (exact ? 110 : 0) + 48 * match / needed.size() + 28 * titleMatch / needed.size()
                        + (position == 0 ? 14 : 0) - position - 3 * article.index();
                if (plain.contains(fold(terms))) score += 18;
                if (plain.matches(".*\\b(?:boi|because|due to|caused by|tan xa|scattering)\\b.*")) score += 8;
                ranked.add(new Candidate(article, position, sentence, tokens, score));
            }
        }
        ranked.sort(Comparator.comparingInt(Candidate::score).reversed());
        if (ranked.isEmpty()) return null;
        Candidate best = ranked.get(0);
        StringBuilder result = new StringBuilder(best.text());
        var sources = new LinkedHashSet<Article>();
        sources.add(best.article());
        for (var next : ranked) {
            if (next == best || next.text().length() + result.length() > 540) continue;
            if (best.score() - next.score() > 35 || overlap(best.words(), next.words()) >=
                    Math.min(best.words().size(), next.words().size()) * 0.66) continue;
            if (best.article().id() == next.article().id() && best.position() > next.position()) continue;
            result.append(" ").append(next.text());
            sources.add(next.article());
            break;
        }
        result.append(lang.equals("vi") ? "\n\nNguồn: " : "\n\nSources: ");
        for (Article a : sources) {
            result.append("Wikipedia · ").append(clean(a.title())).append(" https://")
                    .append(lang).append(".wikipedia.org/?curid=").append(a.id()).append("\n");
        }
        return result.append("CC BY-SA 4.0").toString();
    }
}

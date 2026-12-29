package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Only a successful provider response can be archived. Local replies and errors are transient. */
record QuestionResult(String text, boolean archivable) {
    private static final Pattern CITATIONS = Pattern.compile("\\n\\n(?:Nguồn|Sources?): ");
    private static final Pattern WIKI = Pattern.compile("https://(?:vi|en)\\.wikipedia\\.org/\\?curid=[1-9][0-9]{0,9}");
    private static final Pattern FORECAST_DATE = Pattern.compile("^([^()\\r\\n]+) \\((\\d{4}-\\d{2}-\\d{2})\\)\\. ");
    private static final Pattern SECRET_PARAMETER = Pattern.compile(
            "(?i)(?:[?#&;]|%26)(?:access_token|auth|token|key|sig|signature|session|secret|password|code)(?:=|%3d)");
    private static final Pattern NESTED_ESCAPE = Pattern.compile("%[a-fA-F0-9]{2}");

    @Override public String toString() { return "QuestionResult[redacted]"; }

    // Re-evaluate both fields with today's rules, including entries saved by older versions.
    static boolean publicHistory(String question, String answer) {
        return QuestionRoute.classify(question) == QuestionRoute.ONLINE && mayArchive(answer);
    }

    static QuestionResult message(String text) {
        return new QuestionResult(text, false);
    }

    static QuestionResult sourced(String text) {
        return new QuestionResult(text, mayArchive(text));
    }

    private static boolean mayArchive(String text) {
        if (text == null || text.length() > 6000) return false;
        var split = CITATIONS.split(text, -1);
        if (split.length != 2) return false;
        String body = split[0];
        // The provider's ISO date is not a phone number. Limit the exception to its fixed position.
        if (split[1].equals("Open-Meteo https://open-meteo.com/")) {
            var date = FORECAST_DATE.matcher(body);
            if (date.find()) {
                try { java.time.LocalDate.parse(date.group(2)); }
                catch (java.time.DateTimeException invalid) { return false; }
                body = date.group(1) + " · " + body.substring(date.end());
            }
        }
        if (SensitiveData.privateAnswer(body)) return false;
        int count = 0;
        for (String line : split[1].split("\\n", -1)) {
            if (line.equals("CC BY-SA 4.0") || line.equals("Google Search") || line.equals("Google Tìm kiếm"))
                continue;
            int space = line.lastIndexOf(' ');
            if (space <= 0 || SensitiveData.privateQuery(line.substring(0, space))) return false;
            String url = line.substring(space + 1);
            if (WebAnswers.safeLink(url) == null) return false;
            if (!WIKI.matcher(url).matches()) {
                try {
                    String value = java.net.URLDecoder.decode(url.substring(8), "UTF-8");
                    if (NESTED_ESCAPE.matcher(value).find() || SECRET_PARAMETER.matcher(value).find()
                            || SensitiveData.privateQuery(value)) return false;
                } catch (IllegalArgumentException | java.io.UnsupportedEncodingException ex) {
                    return false;
                }
            }
            count++;
        }
        return count > 0 && count <= 15;
    }
}

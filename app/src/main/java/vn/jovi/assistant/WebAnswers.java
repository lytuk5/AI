package vn.jovi.assistant;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.URLEncoder;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Pattern;

/** Request only public search terms or the city supplied by the speaker. Never run remote text. */
final class WebAnswers {
    static QuestionResult lookup(Context context, WebRequest request, String text, Locale locale) throws Exception {
        if (SensitiveData.privateQuery(text)) return QuestionResult.message(context.getString(R.string.local_not_sent));
        String language = WebSummary.language(text, locale);
        if (WebSummary.weather(text)) {
            String city = WeatherContext.forecastCity(text);
            if (city.isEmpty()) return QuestionResult.message(context.getString(R.string.web_city));
            String result = forecast(request, city, language, WeatherContext.dayIndex(text), locale);
            return result == null ? QuestionResult.message(context.getString(R.string.web_no_forecast)) : QuestionResult.sourced(result);
        }
        String terms = WebSummary.terms(text);
        if (terms.length() > 200) return QuestionResult.message(context.getString(R.string.ai_question_too_long));
        if (terms.isEmpty()) return QuestionResult.message(context.getString(R.string.web_uncertain));
        String result = wikipedia(request, terms, language);
        return result == null ? QuestionResult.message(context.getString(R.string.web_uncertain)) : QuestionResult.sourced(result);
    }

    private static String encode(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8");
    }

    static String wikipedia(WebRequest request, String terms, String language) throws Exception {
        if (!("vi".equals(language) || "en".equals(language)) || terms == null || terms.length() > 200
                || SensitiveData.privateQuery(terms)) return null;
        String site = "https://" + language + ".wikipedia.org";
        String url = site + "/w/api.php?action=query&format=json&formatversion=2&generator=search"
                + "&gsrsearch=" + encode(terms) + "&gsrlimit=5&prop=extracts%7Cpageprops&ppprop=disambiguation"
                + "&exintro=1&explaintext=1&exchars=1200&exlimit=5&redirects=1";
        JSONObject reply = request.json(url, null);
        if (reply.has("error")) throw new WebRequest.HttpError(503);
        JSONObject query = reply.optJSONObject("query");
        JSONArray pages = query == null ? null : query.optJSONArray("pages");
        if (pages == null) return null;
        var articles = new ArrayList<WebSummary.Article>();
        for (int i = 0; i < pages.length() && i < 5; i++) {
            var page = pages.optJSONObject(i);
            if (page == null) continue;
            var props = page.optJSONObject("pageprops");
            if (!(page.opt("ns") instanceof Integer ns) || ns != 0
                    || !(page.opt("pageid") instanceof Integer id) || id < 1
                    || !(page.opt("title") instanceof String title) || title.isBlank()
                    || title.length() > 120 || INVALID_PROSE.matcher(title).find()
                    || !(page.opt("extract") instanceof String extract) || extract.length() > 4096
                    || INVALID_PROSE.matcher(extract).find()
                    || (props != null && props.has("disambiguation"))) continue;
            Object index = page.has("index") ? page.opt("index") : 5;
            if (index instanceof Integer rank && rank > 0 && rank <= 5)
                articles.add(new WebSummary.Article(id, rank, title, extract));
        }
        return WebSummary.summarize(terms, language, articles);
    }

    record Place(String name, double latitude, double longitude, ZoneId zone) {}

    private static boolean validLabel(Object value) {
        return value instanceof String label && !label.isBlank() && label.length() <= 120
                && !INVALID_PROSE.matcher(label).find() && !label.contains("\n") && !label.contains("\t");
    }

    static Place selectPlace(JSONArray places, String city, boolean vi) {
        Place best = null;
        int bestScore = 0;
        for (int i = 0; places != null && i < places.length() && i < 5; i++) {
            var p = places.optJSONObject(i);
            if (p == null || !validLabel(p.opt("name")) || !validLabel(p.opt("country"))
                    || !(p.opt("latitude") instanceof Number lat) || !(p.opt("longitude") instanceof Number lon)
                    || !(Math.abs(lat.doubleValue()) <= 90 && Math.abs(lon.doubleValue()) <= 180)) continue;
            ZoneId zone = ForecastData.zone(p.opt("timezone"));
            if (zone == null) continue;
            String name = WebSummary.clean((String) p.opt("name"));
            int score = ForecastData.cityScore(city, name, vi && "VN".equals(p.opt("country_code")));
            if (score <= bestScore) continue;
            bestScore = score;
            if (validLabel(p.opt("admin1"))) {
                String region = WebSummary.clean((String) p.opt("admin1"));
                if (ForecastData.cityScore(name, region, false) == 0) name += ", " + region;
            }
            best = new Place(name + ", " + WebSummary.clean((String) p.opt("country")),
                    lat.doubleValue(), lon.doubleValue(), zone);
        }
        return best;
    }

    static String forecast(WebRequest request, String city, String language, int day,
                           Locale locale) throws Exception {
        if (!("vi".equals(language) || "en".equals(language)) || city == null || city.isBlank() || city.length() > 60
                || day < 0 || day > 2 || SensitiveData.privateQuery(city)) return null;
        boolean vi = language.equals("vi");
        String search = ForecastData.searchName(city, vi);
        var geocoding = request.json("https://geocoding-api.open-meteo.com/v1/search?name="
                + encode(search) + "&count=5&language=" + language, null);
        Place place = selectPlace(geocoding.optJSONArray("results"), search, vi);
        if (place == null || geocoding.has("error")) return null;
        var model = request.json("https://api.open-meteo.com/v1/forecast?latitude=" + place.latitude
                + "&longitude=" + place.longitude + (day == 0 ? "&current=temperature_2m,relative_humidity_2m" : "")
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                + "&forecast_days=" + (day + 1) + "&timezone=" + encode(place.zone.getId()), null);
        return forecastText(model, place, day, vi, locale, Instant.now());
    }

    static String forecastText(JSONObject model, Place place, int day, boolean vi, Locale locale, Instant now) {
        if (day < 0 || day > 2 || model.has("error")
                || !ForecastData.sameGrid(place.latitude, place.longitude, model.opt("latitude"), model.opt("longitude"))
                || !place.zone.getId().equals(model.opt("timezone"))) return null;
        var daily = model.optJSONObject("daily");
        var units = model.optJSONObject("daily_units");
        if (daily == null || units == null || !"°C".equals(units.opt("temperature_2m_min"))
                || !"°C".equals(units.opt("temperature_2m_max"))) return null;
        JSONArray days = daily.optJSONArray("time");
        JSONArray lows = daily.optJSONArray("temperature_2m_min");
        JSONArray highs = daily.optJSONArray("temperature_2m_max");
        if (days == null || days.length() != day + 1 || lows == null || lows.length() != days.length()
                || highs == null || highs.length() != days.length()
                || !(lows.opt(day) instanceof Number min) || !(highs.opt(day) instanceof Number max)) return null;
        for (int i = 0; i <= day; i++) {
            if (!validForecastDate(now, place.zone, days.opt(i), i)) return null;
        }
        double low = min.doubleValue(), high = max.doubleValue();
        if (!(low >= -100 && high <= 70 && low <= high)) return null;
        JSONArray chances = daily.optJSONArray("precipitation_probability_max");
        int rain = chances != null && chances.length() == days.length()
                && "%".equals(units.opt("precipitation_probability_max")) ? percent(chances.opt(day)) : -1;
        StringBuilder result = new StringBuilder(place.name).append(" (").append(days.opt(day)).append("). ");
        if (day == 0) {
            var current = model.optJSONObject("current");
            var currentUnits = model.optJSONObject("current_units");
            if (current == null || currentUnits == null || !"°C".equals(currentUnits.opt("temperature_2m"))
                    || !"%".equals(currentUnits.opt("relative_humidity_2m"))
                    || !(current.opt("time") instanceof String stamp)
                    || !ForecastData.freshCurrent(stamp, place.zone, now)) return null;
            String time = stamp.substring(11);
            int humidity = percent(current.opt("relative_humidity_2m"));
            if (!(current.opt("temperature_2m") instanceof Number degrees)) return null;
            double temperature = degrees.doubleValue();
            if (humidity < 0 || !(temperature >= -100 && temperature <= 70)) return null;
            result.append(String.format(locale, vi ? "Lúc %s giờ địa phương, %.1f°C, độ ẩm %d%%. "
                    : "At %s local time, %.1f°C, humidity %d%%. ", time, temperature, humidity));
        }
        result.append(String.format(locale, vi ? "Dự báo từ %.1f đến %.1f°C." : "Forecast from %.1f to %.1f°C.",
                low, high));
        if (rain >= 0) result.append(vi ? " Xác suất mưa cao nhất trong ngày là "
                : " Peak chance of precipitation is ").append(rain).append("%.");
        else result.append(vi ? " Chưa có dữ liệu xác suất mưa." : " Precipitation probability is unavailable.");
        return result.append(vi ? "\n\nNguồn: " : "\n\nSource: ").append("Open-Meteo https://open-meteo.com/").toString();
    }

    static int percent(Object value) {
        if (!(value instanceof Number number)) return -1;
        double n = number.doubleValue();
        return n >= 0 && n <= 100 && n == Math.rint(n) ? (int) n : -1;
    }

    static boolean validForecastDate(Instant now, ZoneId zone, Object date, int day) {
        return date instanceof String iso && validForecastDate(now.atZone(zone).toLocalDate().toString(), iso, day);
    }

    static boolean validForecastDate(String first, String date, int day) {
        if (day < 0 || day > 2 || first == null || date == null || first.length() != 10 || date.length() != 10)
            return false;
        try {
            return java.time.LocalDate.parse(first).plusDays(day).toString().equals(date);
        } catch (java.time.DateTimeException badDate) {
            return false;
        }
    }

    private static final Pattern DOMAIN = Pattern.compile(
            "(?i)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{0,62}");
    private static final Pattern INVALID_LINK = Pattern.compile("(?i)[\\p{Cc}\\p{Cf}\\p{Cs}]|%(?:00|0a|0d)");
    static String safeLink(String raw) {
        if (raw == null || raw.length() > 2048 || INVALID_LINK.matcher(raw).find()) return null;
        try {
            URI uri = URI.create(raw);
            if ("https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
                    && uri.getHost().equals(uri.getRawAuthority()) && DOMAIN.matcher(uri.getHost()).matches()
                    && !uri.getHost().matches("(?i).*\\.(?:local|localhost|internal)")) {
                String link = uri.toASCIIString();
                return link.length() <= 2048 ? link : null;
            }
        } catch (IllegalArgumentException ignored) { }
        return null;
    }

    // Google requires associated Search Suggestions to be displayed unmodified. This
    // text-only client cannot reproduce the supplied HTML/CSS and must not strip it.
    static boolean requiresSuggestions(JSONObject json) {
        return json.opt("searchSuggestions") instanceof String suggestions && !suggestions.isBlank();
    }

    private static final Pattern INVALID_PROSE = Pattern.compile(
            "(?im)https?://|^\\s*(?:nguồn|sources?)\\s*[:：]|[\\p{Cs}\\p{Cf}\\p{Cc}&&[^\\n\\t]]");

    static boolean validAnswer(String answer) {
        return answer != null && answer.length() <= 3200 && answer.codePointCount(0, answer.length()) <= 1800
                && !INVALID_PROSE.matcher(answer).find()
                && answer.codePoints().anyMatch(Character::isLetterOrDigit);
    }

    static String grounded(JSONObject json, boolean vi) throws Exception {
        if (json.length() != 3 || !(json.opt("answer") instanceof String answer)
                || !validAnswer(answer) || !"".equals(json.opt("searchSuggestions"))) return null;
        JSONArray sources = json.optJSONArray("sources");
        if (sources == null || sources.length() < 1 || sources.length() > 5) return null;
        var links = new ArrayList<String>();
        for (int i = 0; i < sources.length(); i++) {
            var item = sources.optJSONObject(i);
            if (item == null || item.length() != 2 || !(item.opt("url") instanceof String raw)
                    || !(item.opt("title") instanceof String title) || title.isBlank()
                    || title.length() > 120 || INVALID_PROSE.matcher(title).find()
                    || title.contains("\n") || title.contains("\t")
                    || title.contains("<") || title.contains(">")) return null;
            String url = safeLink(raw);
            if (url == null) return null;
            links.add(title + " " + url);
        }
        return answer + (vi ? "\n\nNguồn: " : "\n\nSources: ") + String.join("\n", links);
    }
}

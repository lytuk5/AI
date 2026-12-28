package vn.jovi.assistant;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.URI;
import java.net.URLEncoder;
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
            return result == null ? QuestionResult.message(context.getString(R.string.web_city)) : QuestionResult.sourced(result);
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
                + "&exintro=1&explaintext=1&exchars=1400&exlimit=5&redirects=1";
        JSONObject reply = request.json(url, null);
        if (reply.has("error")) throw new WebRequest.HttpError(503);
        JSONObject query = reply.optJSONObject("query");
        JSONArray pages = query == null ? null : query.optJSONArray("pages");
        if (pages == null) return null;
        var articles = new ArrayList<WebSummary.Article>();
        for (int i = 0; i < pages.length() && i < 5; i++) {
            var page = pages.getJSONObject(i);
            var props = page.optJSONObject("pageprops");
            if (page.optInt("ns", -1) != 0 || page.optInt("pageid") < 1
                    || (props != null && props.has("disambiguation"))) continue;
            articles.add(new WebSummary.Article(page.getInt("pageid"), page.optInt("index", 5),
                    page.getString("title"), page.optString("extract", "")));
        }
        return WebSummary.summarize(terms, language, articles);
    }

    static String forecast(WebRequest request, String city, String language, boolean tomorrow,
                           Locale locale) throws Exception {
        return forecast(request, city, language, tomorrow ? 1 : 0, locale);
    }

    static String forecast(WebRequest request, String city, String language, int day,
                           Locale locale) throws Exception {
        if (!("vi".equals(language) || "en".equals(language)) || city == null || city.length() > 60
                || day < 0 || day > 2 || SensitiveData.privateQuery(city)) return null;
        var places = request.json("https://geocoding-api.open-meteo.com/v1/search?name="
                + encode(city) + "&count=1&language=" + language, null).optJSONArray("results");
        if (places == null || places.length() == 0) return null;
        var place = places.getJSONObject(0);
        double latitude = place.getDouble("latitude"), longitude = place.getDouble("longitude");
        if (!(Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180)) return null;
        String cityName = WebSummary.clean(place.getString("name"));
        String country = WebSummary.clean(place.optString("country", ""));
        if (cityName.isEmpty() || cityName.length() > 120 || country.length() > 120) return null;
        String name = country.isEmpty() ? cityName : cityName + ", " + country;
        var model = request.json("https://api.open-meteo.com/v1/forecast?latitude=" + latitude
                + "&longitude=" + longitude + "&current=temperature_2m,relative_humidity_2m"
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                + "&forecast_days=" + (day + 1) + "&timezone=auto", null);
        var daily = model.getJSONObject("daily");

        double low = daily.getJSONArray("temperature_2m_min").getDouble(day);
        double high = daily.getJSONArray("temperature_2m_max").getDouble(day);
        if (!(low >= -100 && high <= 70 && low <= high)) return null;
        String date = daily.getJSONArray("time").getString(day);
        if (!date.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}")) return null;
        int rain = daily.getJSONArray("precipitation_probability_max").optInt(day, -1);
        boolean vi = language.equals("vi");
        StringBuilder result = new StringBuilder(name).append(" (")
                .append(date).append("). ");
        if (day == 0) {
            var current = model.getJSONObject("current");
            String stamp = current.getString("time");
            if (!stamp.startsWith(date + "T") || !stamp.substring(11).matches("(?:[01][0-9]|2[0-3]):[0-5][0-9]")) return null;
            String time = stamp.substring(11);
            int humidity = current.getInt("relative_humidity_2m");
            double temperature = current.getDouble("temperature_2m");
            if (humidity < 0 || humidity > 100 || !(temperature >= -100 && temperature <= 70)) return null;
            result.append(String.format(locale, vi ? "Lúc %s, %.1f°C, độ ẩm %d%%. "
                    : "At %s, %.1f°C, humidity %d%%. ", time, temperature, humidity));
        }
        result.append(String.format(locale, vi ? "Dự báo từ %.1f đến %.1f°C." : "Forecast from %.1f to %.1f°C.",
                low, high));
        if (rain >= 0 && rain <= 100) result.append(vi ? " Xác suất mưa cao nhất trong ngày là "
                : " Peak chance of precipitation is ").append(rain).append("%.");
        return result.append(vi ? "\n\nNguồn: " : "\n\nSource: ").append("Open-Meteo https://open-meteo.com/").toString();
    }

    private static final Pattern ANCHOR = Pattern.compile(
            "(?is)<a\\b[^>]*\\bhref\\s*=\\s*([\"'])([^\"']+)\\1[^>]*>(.*?)</a>");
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

    /** TextView receives inert text. Never render HTML, load images, or invoke a browser here. */
    static String grounded(JSONObject json, boolean vi) throws Exception {
        if (!(json.opt("answer") instanceof String raw)) return null;
        String answer = raw.trim();
        JSONArray sources = json.optJSONArray("sources");
        if (answer.isEmpty() || answer.length() > 3200 || sources == null || sources.length() > 5
                || Pattern.compile("(?im)https?://|^\\s*(?:nguồn|sources?)\\s*[:：]|[\\p{Cs}\u202a-\u202e\u2066-\u2069]").matcher(answer).find()) return null;
        var links = new ArrayList<String>();
        for (int i = 0; i < sources.length() && i < 5; i++) {
            var item = sources.getJSONObject(i);
            String url = safeLink(item.optString("url"));
            if (url == null) return null;
            String title = WebSummary.clean(item.optString("title"));
            if (title.isEmpty() || title.length() > 120) title = URI.create(url).getHost();
            links.add(title + " " + url);
        }
        if (links.isEmpty()) return null;
        var result = new StringBuilder(answer).append(vi ? "\n\nNguồn: " : "\n\nSources: ")
                .append(String.join("\n", links));
        String suggestions = json.optString("searchSuggestions", "").trim();
        if (!suggestions.isEmpty()) {
            if (suggestions.length() > 32768) return null;
            var matcher = ANCHOR.matcher(suggestions);
            var queries = new ArrayList<String>();
            while (matcher.find()) {
                String link = safeLink(matcher.group(2).replace("&amp;", "&"));
                String label = WebSummary.clean(matcher.group(3).replaceAll("<[^>]+>", "")
                        .replace("&amp;", "&").replace("&#39;", "’").replace("&quot;", "\""));
                if (link == null || label.isEmpty() || label.length() > 300 || queries.size() == 10) return null;
                String host = URI.create(link).getHost();
                if (!host.equals("google.com") && !host.endsWith(".google.com")) return null;
                queries.add(label + " " + link);
            }
            if (queries.isEmpty()) return null;
            result.append(vi ? "\nGoogle Tìm kiếm\n" : "\nGoogle Search\n").append(String.join("\n", queries));
        }
        return result.toString();
    }
}

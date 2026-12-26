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
    static String lookup(Context context, WebRequest request, String text, Locale locale) throws Exception {
        if (SensitiveData.privateQuery(text)) return context.getString(R.string.local_not_sent);
        String language = WebSummary.language(text, locale);
        if (WebSummary.weather(text)) {
            String city = WebSummary.city(text);
            if (city.isEmpty()) return context.getString(R.string.web_city);
            String result = forecast(request, city, language, WebSummary.tomorrow(text), locale);
            return result == null ? context.getString(R.string.web_city) : result;
        }
        String terms = WebSummary.terms(text);
        if (terms.length() > 200) return context.getString(R.string.ai_question_too_long);
        if (terms.isEmpty()) return context.getString(R.string.web_uncertain);
        String result = wikipedia(request, terms, language);
        return result == null ? context.getString(R.string.web_uncertain) : result;
    }

    private static String encode(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8");
    }

    static String wikipedia(WebRequest request, String terms, String language) throws Exception {
        if (SensitiveData.privateQuery(terms)) return null;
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
        if (SensitiveData.privateQuery(city)) return null;
        var places = request.json("https://geocoding-api.open-meteo.com/v1/search?name="
                + encode(city) + "&count=1&language=" + language, null).optJSONArray("results");
        if (places == null || places.length() == 0) return null;
        var place = places.getJSONObject(0);
        String name = WebSummary.clean(place.getString("name") + ", " + place.optString("country", ""));
        var model = request.json("https://api.open-meteo.com/v1/forecast?latitude=" + place.getDouble("latitude")
                + "&longitude=" + place.getDouble("longitude") + "&current=temperature_2m,relative_humidity_2m"
                + "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max"
                + "&forecast_days=2&timezone=auto", null);
        var daily = model.getJSONObject("daily");
        int day = tomorrow ? 1 : 0;
        int rain = daily.getJSONArray("precipitation_probability_max").optInt(day, -1);
        boolean vi = language.equals("vi");
        StringBuilder result = new StringBuilder(name).append(" (")
                .append(daily.getJSONArray("time").getString(day)).append("). ");
        if (!tomorrow) {
            var current = model.getJSONObject("current");
            String time = current.getString("time").split("T")[1];
            result.append(String.format(locale, vi ? "Lúc %s, %.1f°C, độ ẩm %d%%. "
                    : "At %s, %.1f°C, humidity %d%%. ", time, current.getDouble("temperature_2m"),
                    current.getInt("relative_humidity_2m")));
        }
        result.append(String.format(locale, vi ? "Dự báo từ %.1f đến %.1f°C." : "Forecast from %.1f to %.1f°C.",
                daily.getJSONArray("temperature_2m_min").getDouble(day),
                daily.getJSONArray("temperature_2m_max").getDouble(day)));
        if (rain >= 0 && rain <= 100) result.append(vi ? " Xác suất mưa cao nhất trong ngày là "
                : "Peak chance of precipitation is ").append(rain).append("%.");
        return result.append(vi ? "\n\nNguồn: " : "\n\nSource: ").append("Open-Meteo https://open-meteo.com/").toString();
    }

    private static final Pattern ANCHOR = Pattern.compile(
            "(?is)<a\\b[^>]*\\bhref\\s*=\\s*([\"'])([^\"']+)\\1[^>]*>(.*?)</a>");
    private static String safeLink(String raw) {
        try {
            URI uri = URI.create(raw.replace("&amp;", "&"));
            if ("https".equals(uri.getScheme()) && uri.getHost() != null && uri.getUserInfo() == null
                    && uri.getPort() == -1 && raw.length() <= 2048) return uri.toASCIIString();
        } catch (IllegalArgumentException ignored) { }
        return null;
    }

    /** TextView receives inert text. Never render HTML, load images, or invoke a browser here. */
    static String grounded(JSONObject json, boolean vi) throws Exception {
        String answer = json.optString("answer", "").trim();
        JSONArray sources = json.optJSONArray("sources");
        if (answer.isEmpty() || answer.length() > 3200 || sources == null) return null;
        var links = new ArrayList<String>();
        for (int i = 0; i < sources.length() && i < 5; i++) {
            var item = sources.getJSONObject(i);
            String url = safeLink(item.optString("url"));
            if (url == null) continue;
            String title = WebSummary.clean(item.optString("title"));
            if (title.length() > 120) title = title.substring(0, 120);
            links.add(title + " " + url);
        }
        if (links.isEmpty()) return null;
        var result = new StringBuilder(answer).append(vi ? "\n\nNguồn: " : "\n\nSources: ")
                .append(String.join("\n", links));
        String suggestions = json.optString("searchSuggestions", "").trim();
        if (!suggestions.isEmpty()) {
            var matcher = ANCHOR.matcher(suggestions);
            var queries = new ArrayList<String>();
            while (matcher.find()) {
                String link = safeLink(matcher.group(2));
                String label = WebSummary.clean(matcher.group(3).replaceAll("<[^>]+>", "")
                        .replace("&amp;", "&").replace("&#39;", "’").replace("&quot;", "\""));
                if (link == null || label.isEmpty()) return null;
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

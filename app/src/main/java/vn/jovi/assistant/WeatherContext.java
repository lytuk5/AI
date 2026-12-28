package vn.jovi.assistant;

import java.util.regex.Pattern;

/** A single conversation's last explicit city. No GPS, transcript or persistent storage. */
final class WeatherContext {
    private static final long MAX_AGE_MS = 120_000L;
    private static final Pattern DAY = Pattern.compile(
            "\\b(?:(?:vao|cho|for) )?(ngay kia|ngay mot|(?:the )?day after tomorrow|ngay mai|mai|tomorrow|(?:ngay )?hom nay|today)\\b(?:['’]s)?");
    // A bare "mai" can mark tomorrow or belong to a place. Keep offsets in the
    // folded string so date removal preserves the original accented city name.
    private static final Pattern PLACE_MAI = Pattern.compile(
            "\\b(?:(?:chiang|chieng|hoang|thanh|bach|tuong|yen|phuc|xuan|huong|binh|dong|tan|van|ngoc|hong|nam|an|truc|kim) mai"
            + "|mai (?:chau|son|dich|hich|pha|lam|dong|thuy|hoa|xa|tien|phu|trung|hung|long|bai))\\b");
    // Resolve overlaps such as "Hội An mai" before considering "An Mai" a place.
    private static final Pattern DATE_BY_CITY = Pattern.compile(
            "\\b(?:(hoi an|long an|nghe an|thuan an|ninh binh|hoa binh|thai binh|quang binh|"
            + "quang nam|ha nam|viet nam) mai|mai (phu quoc|phu yen|phu tho|hoa binh|"
            + "long an|long xuyen|son la|dong nai|dong thap|dong hoi))\\b");
    // Open-Meteo supplies current observations and whole-day ranges only.
    private static final Pattern UNSUPPORTED = Pattern.compile(
            "\\p{N}|\\b(?:hom qua|hom kia|tuan|thang|thu (?:hai|ba|tu|nam|sau|bay)|chu nhat|ngay sau|ngay toi"
            + "|buoi|sang|trua|chieu|dem|toi (?:nay|mai|ngay)|luc (?!nay\\b)|gio (?:sang|chieu|toi)"
            + "|yesterday|tonight|morning|noon|afternoon|evening|night|week|weekend|month|hourly"
            + "|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b");
    private static final Pattern CURRENT = Pattern.compile("\\b(?:hien tai|bay gio|luc nay|now|current)\\b");
    private static final String DATE = "(?:hom nay|mai|ngay mai|ngay kia|ngay mot|bay gio|hien tai)";
    private static final String DATE_EN = "(?:today|tomorrow|(?:the )?day after tomorrow|(?:right )?now)";
    private static final String CONDITION = "(?:(?:troi )?(?:co )?(?:mua|nong|lanh|nang|ret) khong|may do|bao nhieu do)";
    private static final String CONDITION_EN = "(?:will it rain|is it raining|(?:will it be|is it) (?:hot|cold|sunny)|how (?:hot|cold) is it)";
    private static final Pattern FOLLOW_UP = Pattern.compile(
            "(?:(?:the |vay )?con |the |vay )?(?:" + DATE + "(?: thi sao| thi the nao| the nao| ra sao| " + CONDITION
            + ")?|" + CONDITION + "(?: " + DATE + ")?)"
            + "|(?:(?:what about|how about|and) )?(?:" + DATE_EN + "(?: " + CONDITION_EN + ")?|"
            + CONDITION_EN + "(?: " + DATE_EN + ")?)");
    // "What about ..." can change the subject. Reinterpret only a small set of
    // unambiguous city replies. Full forecast questions accept other names too.
    private static final String CITY_REPLY = "(?:(?:o|tai|in) )?((?:tp\\.? ?)?(?:hcm|ho chi minh|ha noi|hai phong|da nang|hue|can tho|"
            + "thu duc|da lat|nha trang|vung tau|bien hoa)|sai ?gon|hanoi|danang|mai chau|"
            + "chiang mai|tokyo|paris|london|new york|singapore|bangkok|seoul|sydney)"
            + "(?: (?:" + DATE + "|" + DATE_EN + "))?(?: thi sao| the nao)?";
    private static final Pattern NEXT_CITY = Pattern.compile("(?:(?:the |vay )?con |what about |how about |and )" + CITY_REPLY);
    private static final Pattern REPLY = Pattern.compile(CITY_REPLY);
    private static final Pattern MISSING_CITY = Pattern.compile(
            "(?:(?:" + DATE + ") )?(?:(?:du bao )?thoi tiet(?: the nao)?|nhiet do|" + CONDITION + ")(?: " + DATE + ")?"
            + "|(?:(?:what(?: is|['’]s) the )?weather(?: like)?|forecast|" + CONDITION_EN + ")(?: " + DATE_EN + ")?");

    private String city;
    private boolean awaitingCity;
    private boolean english;
    private long lastTurn;
    private int lastDay;

    void clear() {
        city = null;
        awaitingCity = false;
        lastTurn = 0;
        lastDay = 0;
    }

    static boolean followUp(String command) {
        return FOLLOW_UP.matcher(command).matches() || NEXT_CITY.matcher(command).matches();
    }

    /** Call once per fresh command with elapsedRealtime(), outside pending confirmations/dictation. */
    String resolve(String phrase, long now) {
        if (now < lastTurn || now - lastTurn >= MAX_AGE_MS) clear();
        if (SensitiveData.privateQuery(phrase)) {
            clear();
            return phrase;
        }
        String raw = CommandParser.command(phrase);
        String command = CommandParser.foldAccents(raw);
        if (WeatherPhrase.nonWeatherWord(raw, command)) {
            clear();
            return phrase;
        }
        var change = (awaitingCity ? REPLY : NEXT_CITY).matcher(command);
        boolean newCity = (awaitingCity || city != null) && change.matches();
        if (newCity || (city != null && FOLLOW_UP.matcher(command).matches())) {
            if (newCity) {
                String place = raw.length() == command.length()
                        ? WeatherPhrase.city(raw.substring(change.start(1), change.end(1))) : "";
                if (place.isEmpty()) {
                    clear();
                    return phrase;
                }
                city = place;
            }
            lastTurn = now;
            if (dateMatcher(command).find() || CURRENT.matcher(command).find()) lastDay = dayIndex(phrase);
            if (lastDay < 0) {
                clear();
                return phrase;
            }
            if (!awaitingCity) english = WeatherPhrase.english(command);
            awaitingCity = false;
            if (english) return "Weather in " + city + switch (lastDay) {
                case 2 -> " the day after tomorrow";
                case 1 -> " tomorrow";
                default -> " today";
            };
            return "Thời tiết ở " + city + switch (lastDay) {
                case 2 -> " ngày kia";
                case 1 -> " ngày mai";
                default -> " hôm nay";
            };
        }
        clear();
        if (WebSummary.weather(phrase) && QuestionRoute.classify(phrase) == QuestionRoute.ONLINE) {
            String place = forecastCity(phrase);
            int day = dayIndex(phrase);
            if (day >= 0 && (!place.isEmpty() || MISSING_CITY.matcher(command).matches())) {
                awaitingCity = place.isEmpty();
                city = awaitingCity ? null : place;
                english = WeatherPhrase.english(command);
                lastTurn = now;
                lastDay = day;
            }
        }
        return phrase;
    }

    private static java.util.regex.Matcher dateMatcher(String command) {
        if (!command.contains("mai")) return DAY.matcher(command);
        StringBuilder dates = new StringBuilder(command);
        var city = DATE_BY_CITY.matcher(command);
        while (city.find()) {
            // Mask the syllable adjacent to "mai" without shifting the date offsets.
            dates.setCharAt(city.start(1) < 0 ? city.start(2) : city.end(1) - 1, '_');
        }
        var place = PLACE_MAI.matcher(dates.toString());
        while (place.find()) {
            int start = place.start() + place.group().indexOf("mai");
            if (start >= 5 && command.startsWith("ngay ", start - 5)) continue;
            dates.replace(start, start + 3, "___");
        }
        return DAY.matcher(dates);
    }

    static int dayIndex(String text) {
        String command = CommandParser.foldAccents(CommandParser.command(text));
        if (UNSUPPORTED.matcher(command).find()) return -1;
        var day = dateMatcher(command);
        if (!day.find()) return 0;
        int index = switch (day.group(1)) {
            case "today", "hom nay", "ngay hom nay" -> 0;
            case "mai", "ngay mai", "tomorrow" -> 1;
            default -> 2;
        };
        return day.find() || (index > 0 && CURRENT.matcher(command).find()) ? -1 : index;
    }

    static String forecastCity(String text) {
        if (SensitiveData.privateQuery(text) || !WebSummary.weather(text) || dayIndex(text) < 0) return "";
        String query = CommandParser.command(text);
        String folded = CommandParser.foldAccents(query);
        if (query.length() != folded.length()) return "";
        var day = dateMatcher(folded);
        if (day.find()) {
            query = (query.substring(0, day.start()).replaceFirst("[, ]+$", "") + " "
                    + query.substring(day.end()).replaceFirst("^[, ]+", "")).trim();
        }
        return WeatherPhrase.city(query);
    }
}

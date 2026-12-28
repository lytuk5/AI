package vn.jovi.assistant;

import java.util.regex.Pattern;

/** A single conversation's last explicit city. No GPS, transcript or persistent storage. */
final class WeatherContext {
    private static final long MAX_AGE_MS = 120_000L;
    private static final Pattern DAY = Pattern.compile(
            "\\b(ngay kia|ngay mot|(?:the )?day after tomorrow|ngay mai|mai|tomorrow|hom nay|today)\\b");
    // A bare "mai" can mark tomorrow or belong to a place. Keep offsets in the
    // folded string so date removal preserves the original accented city name.
    private static final Pattern PLACE_MAI = Pattern.compile(
            "\\b(?:(?:chiang|chieng|hoang|thanh|bach|tuong|yen|phuc|xuan|huong|binh|dong|tan|van|ngoc|hong|nam|an|truc|kim) mai"
            + "|mai (?:chau|son|dich|hich|pha|lam|dong|thuy|hoa|xa|tien|phu|trung|hung|long|bai))\\b");
    private static final Pattern UNSUPPORTED = Pattern.compile(
            "\\b(?:hom qua|hom kia|tuan sau|tuan toi|cuoi tuan|thu (?:hai|ba|tu|nam|sau|bay)|chu nhat"
                    + "|yesterday|next week|weekend|monday|tuesday|wednesday|thursday|friday|saturday|sunday)\\b");
    private static final Pattern FOLLOW_UP = Pattern.compile(
            "(?:(?:the |vay )?con |the |vay )?(?:hom nay|mai|ngay mai|ngay kia|ngay mot)"
                    + "(?: thi sao| thi the nao| the nao| ra sao| co mua khong| troi co mua khong)?"
                    + "|(?:(?:what about|how about|and) )?(?:today|tomorrow|(?:the )?day after tomorrow)"
                    + "|(?:co mua khong|troi co mua khong|may do|bao nhieu do|will it rain)"
                    + "(?: hom nay| mai| ngay mai| ngay kia| ngay mot| today| tomorrow| (?:the )?day after tomorrow)?");

    private String city;
    private long lastTurn;
    private int lastDay;

    void clear() {
        city = null;
        lastTurn = 0;
        lastDay = 0;
    }

    static boolean followUp(String command) {
        return FOLLOW_UP.matcher(command).matches();
    }

    /** Call once per fresh command with elapsedRealtime(), outside pending confirmations/dictation. */
    String resolve(String phrase, long now) {
        if (now < lastTurn || now - lastTurn >= MAX_AGE_MS) clear();
        if (SensitiveData.privateQuery(phrase)) {
            clear();
            return phrase;
        }
        String command = CommandParser.foldAccents(CommandParser.command(phrase));
        if (city != null && followUp(command)) {
            lastTurn = now;
            if (DAY.matcher(command).find()) lastDay = dayIndex(phrase);
            boolean english = command.matches(".*\\b(?:today|tomorrow|will it rain)\\b.*");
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
            if (!place.isEmpty()) {
                city = place;
                lastTurn = now;
                lastDay = dayIndex(phrase);
            }
        }
        return phrase;
    }

    private static java.util.regex.Matcher dateMatcher(String command) {
        StringBuilder dates = new StringBuilder(command);
        var place = PLACE_MAI.matcher(command);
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
        int index = switch (day.group()) {
            case "today", "hom nay" -> 0;
            case "mai", "ngay mai", "tomorrow" -> 1;
            default -> 2;
        };
        return day.find() ? -1 : index;
    }

    static String forecastCity(String text) {
        if (SensitiveData.privateQuery(text) || dayIndex(text) < 0) return "";
        String query = java.text.Normalizer.normalize(CommandParser.command(text), java.text.Normalizer.Form.NFC);
        var day = dateMatcher(CommandParser.foldAccents(query));
        if (day.find()) {
            if (day.end() > query.length()) return "";
            query = (query.substring(0, day.start()) + " " + query.substring(day.end())).trim();
        }
        String city = WebSummary.extractCity(query);
        String folded = CommandParser.foldAccents(city);
        if (SensitiveData.privateQuery(city) || folded.equals("dau") || folded.matches(
                ".*\\b(?:tai day|cho toi|nha toi|nha minh|dia chi|vi tri|cho minh|dang o|toi o"
                        + "|my location|my place|home|around me|here|nearby|there|what about|how about"
                        + "|goi|nhan tin|gui|nhap|dat bao thuc|hen gio|call|text|send)\\b.*")) return "";
        return city;
    }
}

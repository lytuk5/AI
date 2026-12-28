package vn.jovi.assistant;

import java.util.regex.Pattern;

/** Only rewrite an entire opening request. Approximate names must be reviewed. */
final class AppNames {
    private static final Pattern REQUEST = Pattern.compile(
            "^(?:oi[, ]+)?(?:(?:ban|hay|vui long|lam on|(?:cho|giup) (?:toi|minh|tui)|please|(?:can|could|would) you(?: please)?) )?"
            + "(mo|vao|bat|open|launch|start) (?:(?:cho|giup|dum) (?:toi|minh|tui|tao) )?"
            + "(?:(?:the )?(?:app|application|ung dung) )?(.+?)"
            + "(?:,? (?:cho|giup|dum|gium) (?:toi|minh|tao|tui|to|em)| for me)?"
            + "(?:,? (?:voi|di|nhe|nha|please))?$");
    private static final Pattern EXTRA = Pattern.compile(
            "\\b(?:roi|va|then|and|gui|nhan tin|goi|call|send|text|tim|search|play|phat|dont|not|dung|khong|huy|cancel|nhac|music|otp|password|mat khau)\\b");

    static String polite(String phrase) {
        String raw = CommandParser.command(phrase);
        String folded = CommandParser.foldAccents(raw);
        if (raw.length() != folded.length() || raw.length() > 160) return phrase;
        var m = REQUEST.matcher(folded);
        if (!m.matches() || !safe(m.group(2))) return phrase;
        String label = raw.substring(m.start(2), m.end(2));
        if (m.group(1).equals("bat") && alias(label).isEmpty()) return phrase;
        String candidate = "open " + label;
        if (DeviceInput.parse(candidate) != null || !CommandSession.simpleLaunch(candidate)) return phrase;
        if (AppCommands.opensApp(phrase) && raw.endsWith(" " + label)
                && AppPolicy.foldLabel(AppCommands.label(phrase)).equals(m.group(2))) return phrase;
        return candidate;
    }

    static boolean safe(String label) {
        String folded = AppPolicy.foldLabel(label);
        return folded.length() >= 2 && folded.length() <= 64
                && folded.matches("[a-z0-9][a-z0-9 .+_-]*") && !EXTRA.matcher(folded).find()
                && !AppPolicy.financialName(label);
    }

    static String alias(String label) {
        return switch (AppPolicy.foldLabel(label).replace(" ", "")) {
            case "phay", "phaybuc", "pheibuc", "facebok", "fb", "facebook" -> "Facebook";
            case "zlo", "gialo", "zalo" -> "Zalo";
            case "diutup", "dutup", "iutup", "iutip", "youtup", "youtube", "yt" -> "YouTube";
            case "titoc", "tittoc", "tichtoc", "tictoc", "tiktok" -> "TikTok";
            case "mesengio", "mesenjo", "mesenger", "mess", "messenger" -> "Messenger";
            case "oatap", "whatsapp" -> "WhatsApp";
            case "shoppi", "soppi", "shope", "shopee" -> "Shopee";
            case "spotifai", "spotify", "spottiphai", "sopotiphai", "sopottiphai", "spotfy" -> "Spotify";
            case "ins", "insta", "instagram", "instgram" -> "Instagram";
            case "gugomap", "gugomaps", "googlemaps", "bando", "gugolmap" -> "Google Maps";
            case "chatgipiti", "chatgpt" -> "ChatGPT";
            case "telegram", "telegramm" -> "Telegram";
            default -> "";
        };
    }

    static String official(String canonical) {
        return switch (canonical) {
            case "Facebook" -> "com.facebook.katana";
            case "Zalo" -> "com.zing.zalo";
            case "YouTube" -> "com.google.android.youtube";
            case "TikTok" -> "com.zhiliaoapp.musically";
            case "Messenger" -> "com.facebook.orca";
            case "WhatsApp" -> "com.whatsapp";
            case "Shopee" -> "com.shopee.vn";
            case "Spotify" -> "com.spotify.music";
            case "Instagram" -> "com.instagram.android";
            case "Google Maps" -> "com.google.android.apps.maps";
            case "ChatGPT" -> "com.openai.chatgpt";
            case "Telegram" -> "org.telegram.messenger";
            default -> "";
        };
    }

    // Damerau distance with adjacent swaps, bounded to small launcher labels.
    static boolean close(String target, String label) {
        String a = AppPolicy.foldLabel(target).replace(" ", "");
        String b = AppPolicy.foldLabel(label).replace(" ", "");
        int limit = Math.min(a.length(), b.length()) >= 9 ? 2 : 1;
        if (Math.min(a.length(), b.length()) < 4 || Math.max(a.length(), b.length()) > 64
                || Math.abs(a.length()-b.length()) > limit || !a.matches("[a-z]+") || !b.matches("[a-z]+")) return false;
        int[][] d = new int[a.length()+1][b.length()+1];
        for (int k=0; k<=a.length(); k++) d[k][0] = k;
        for (int k=0; k<=b.length(); k++) d[0][k] = k;
        for (int i=1; i<=a.length(); i++) {
            for (int k=1; k<=b.length(); k++) {
                int cost = a.charAt(i-1) == b.charAt(k-1) ? 0 : 1;
                int best = Math.min(d[i-1][k-1]+cost, 1+Math.min(d[i-1][k], d[i][k-1]));
                if (i>1 && k>1 && a.charAt(i-1)==b.charAt(k-2) && a.charAt(i-2)==b.charAt(k-1))
                    best = Math.min(best, d[i-2][k-2]+1);
                d[i][k] = best;
            }
        }
        return d[a.length()][b.length()] <= limit;
    }
}

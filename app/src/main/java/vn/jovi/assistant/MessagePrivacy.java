package vn.jovi.assistant;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class MessagePrivacy {
    // App names and transaction senders can themselves identify private notifications.
    private static final Pattern FINANCIAL = Pattern.compile(
            "(?:bank|ngan hang|vietcombank|vietinbank|agribank|techcombank|momo|zalopay|"
                    + "\\b(?:bidv|vcb|vib|acb|vnpay|tpb|shopeepay|viettel money|bien dong so du)\\b)");

    // A sender's name and the message itself are untrusted even when the app is allowed.
    private static final Pattern DIRECTION = Pattern.compile("[\u202a-\u202e\u2066-\u2069]");
    private static final Pattern SHORT_CODE = Pattern.compile("(?:\\p{Nd}[\\s.\\-]*){4,5}[!?]?");
    private static final Pattern SECRET_PROMPT = Pattern.compile(
            "(?:^| )(?:" + SensitiveData.OTP_LABEL + "|password|pass ?code|passphrase|mat khau|ma (?:xac nhan|xac thuc|xac minh|pin|bao mat|dang nhap)"
                    + "|verification code|security code|api ?key|client secret|access token|recovery phrase|private key)"
                    + "(?: is| la)?$");

    static boolean secretPrompt(String text) {
        String end = text.substring(Math.max(0, text.length() - 150));
        String normalized = Normalizer.normalize(end, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        String value = CommandParser.foldAccents(normalized).replaceAll("\\p{Cf}", "")
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        return SECRET_PROMPT.matcher(value).find();
    }

    static boolean protectedText(String text) {
        if (text == null || text.length() > 3000 || DIRECTION.matcher(text).find()
                || SensitiveData.protectedContent(text)) return true;
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        if (SHORT_CODE.matcher(normalized.replaceAll("\\p{Cf}", "").trim()).matches()) return true;
        String value = CommandParser.foldAccents(normalized)
                .replaceAll("\\p{Cf}", "").replaceAll("[^\\p{L}\\p{N}]+", " ");
        return FINANCIAL.matcher(value).find() || AppPolicy.paymentBrand(value);
    }

    static boolean fresh(long now, long readAt) {
        return now >= readAt && now - readAt < 120_000L;
    }
}

package vn.jovi.assistant;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

final class MessagePrivacy {
    // App names and transaction senders can themselves identify private notifications.
    private static final Pattern FINANCIAL = Pattern.compile(
            "(?:bank|ngan hang|vietcombank|vietinbank|agribank|techcombank|momo|zalopay|"
                    + "\\b(?:bidv|vcb|vib|acb|vnpay|tpb|shopeepay|viettel money|bien dong so du)\\b)");

    static boolean protectedText(String text) {
        if (text == null || text.length() > 3000 || SensitiveData.protectedContent(text)) return true;
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        String value = CommandParser.foldAccents(normalized)
                .replaceAll("\\p{Cf}", "").replaceAll("[^\\p{L}\\p{N}]+", " ");
        return FINANCIAL.matcher(value).find() || AppPolicy.paymentBrand(value);
    }

    static boolean fresh(long now, long readAt) {
        return now >= readAt && now - readAt < 120_000L;
    }
}

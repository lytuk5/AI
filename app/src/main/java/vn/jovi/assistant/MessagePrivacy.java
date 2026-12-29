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
    private static final Pattern SHORT_CODE = Pattern.compile("(?:\\p{Nd}[\\s\\p{Z}\\p{Pd}.·•−]*){4,5}[!?]?");
    private static final int CONTEXT_LIMIT = 150;
    private static final Pattern SECRET_PROMPT = Pattern.compile(
            "(?:^| )(?:" + SensitiveData.OTP_LABEL + "|password|pass ?code|passphrase|mat khau|mat ma"
            + "|ma (?:xac nhan|xac thuc|xac minh|pin|bao mat|dang nhap|mo khoa|du phong|khoi phuc|bao ve"
            + "|kich hoat|truy cap|giao dich|thanh toan|dung (?:1|mot) lan)|mat khau wi ?fi"
            + "|(?:verification|security|backup|recovery|unlock|activation|access|login|one time|payment) code"
            + "|api ?key|client secret|(?:access|refresh|session) token|seed phrase|secret key"
            + "|recovery phrase|private key|cum tu khoi phuc|khoa rieng tu)"
                    + "(?: cua (?:ban|toi|minh|anh|em))?(?: is| la)?(?: gi| what| bao nhieu| nhe| nha)?$");

    static boolean secretPrompt(String text) {
        String end = text.substring(Math.max(0, text.length() - CONTEXT_LIMIT));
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
        return (!normalized.contains(":") && !normalized.contains("/") && SensitiveData.spokenCode(value))
                || FINANCIAL.matcher(value).find() || AppPolicy.paymentBrand(value);
    }

    // Only a bounded suffix lives during inspection. Including short consecutive bubbles
    // lets us catch "O" / "T" / "P" or "Mã" / "xác" / "minh" without storing a thread.
    static String appendContext(String previous, CharSequence current) {
        if (current == null || current.length() == 0) return previous;
        String end = current.subSequence(Math.max(0, current.length() - CONTEXT_LIMIT), current.length()).toString();
        if (previous == null || end.length() == CONTEXT_LIMIT) return end;
        String joined = previous + " " + end;
        return joined.substring(Math.max(0, joined.length() - CONTEXT_LIMIT));
    }

    // Check the boundary before inserting speaker names, which would break the pattern.
    static boolean protectedPair(CharSequence previous, CharSequence current) {
        if (previous == null || current == null) return false;
        if (previous.length() > 3000 || current.length() > 3000) return true;
        if (secretPrompt(previous.toString())) return true;
        String end = appendContext(null, previous);
        if (end == null) return false;
        String start = current.subSequence(0, Math.min(current.length(), CONTEXT_LIMIT)).toString();
        return protectedText(end + " " + start)
                || (!start.isEmpty() && Character.isLetter(end.codePointBefore(end.length()))
                && Character.isLetter(start.codePointAt(0)) && protectedText(end + start));
    }

    static boolean fresh(long now, long readAt) {
        return now >= readAt && now - readAt < 120_000L;
    }
}

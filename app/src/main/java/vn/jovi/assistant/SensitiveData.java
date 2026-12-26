package vn.jovi.assistant;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Conservative shared checks for Android speech, accessibility and public lookups.
 * Match the original text before extracting a city or search topic, then check
 * the final term again. No matched content should be logged or reflected.
 */
final class SensitiveData {
    private SensitiveData() {}

    private static final Pattern FORMATTING = Pattern.compile("\\p{Cf}");
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern CREDENTIALS = Pattern.compile(
            "\\b(?:o ?t ?p\\p{Nd}*|password|passcode|passphrase|verification|one ?time(?: password| code)?"
                    + "|(?:security|activation|login|verification|authentication|confirmation|recovery|payment"
                    + "|access|your) code|my pin|two factor|authenticator|api ?key|secret key|seed phrase"
                    + "|recovery phrase|private key|(?:bearer|access) token|mat khau|ma (?:pin|kich hoat"
                    + "|xac minh|xac thuc|bao mat|dang nhap|giao dich|xac nhan|thanh toan|khoi phuc|dung mot lan"
                    + "|truy cap|cua ban|cua toi|cua minh)|khong chia se ma|khoa bi mat"
                    + "|sensitive notification content hidden|noi dung thong bao nhay cam)\\b");
    private static final Pattern FINANCIAL = Pattern.compile(
            "\\b(?:so du|so (?:tai khoan|the)|chuyen khoan|chuyen tien|the tin dung|vi dien tu"
                    + "|bank account|(?:account|available|remaining|current|bank|card|your|my) balance"
                    + "|balance (?:is|due)|(?:routing|account|card) number|credit card|debit card"
                    + "|payment details|cvv|cvc|can cuoc|cccd|cmnd)\\b|\\b(?:stk|balance|pin|ma"
                    + "|code) ?\\p{Nd}{3}|\\b(?:so du|balance|amount) [a-z ]{0,16}\\p{Nd}");
    private static final Pattern PERSONAL = Pattern.compile(
            "\\b(?:(?:dia chi(?: nha)?|vi tri(?: hien tai| bay gio)?|nha|tai khoan|giac ngu|nhip tim"
                    + "|so buoc(?: chan)?|suc khoe|huyet ap|lich su cuoc goi|man hinh|email|hoa don|tien dien"
                    + "|tien nuoc)(?: thang nay)? (?:cua )?(?:toi|minh)|(?:toi|minh) (?:(?:hien |bay gio )?dang |hien |bay gio )?o dau|(?:toi"
                    + "|minh) (?:da )?(?:di|buoc di) (?:duoc )?(?:may|bao nhieu) buoc|where am i|where do i live"
                    + "|my (?:home|address|(?:current |present )?location|account|email|messages?|contacts?"
                    + "|notifications?|screen|files?|calls?|heart rate|steps?|sleep|blood pressure|health"
                    + "|medical|electric(?:ity)? bill|phone number)|how many steps (?:did i|have i)"
                    + "|so nha (?:cua )?(?:toi|minh))\\b");
    private static final Pattern CODE_LABEL = Pattern.compile(
            "\\b(?:code|ma|pin|otp)\\b");
    private static final Pattern CODE_DIGITS = Pattern.compile(
            "(?:\\p{Nd} ?){4}");
    private static final Pattern LONG_DIGITS = Pattern.compile(
            "\\p{Nd}(?:[\\s\\p{Z}().,\\-–—]*\\p{Nd}){5}");
    private static final Pattern SPOKEN_DIGITS = Pattern.compile(
            "\\b(?:khong|mot|hai|ba|bon|tu|nam|sau|bay|tam|chin|zero|one|two|three|four|five|six|seven"
                    + "|eight|nine)(?: (?:khong|mot|hai|ba|bon|tu|nam|sau|bay|tam|chin|zero|one|two|three|four"
                    + "|five|six|seven|eight|nine)){5}\\b");
    private static final Pattern IDENTIFIER = Pattern.compile(
            "[\\p{L}\\p{N}_.+-]@[\\p{L}\\p{N}]|\\b(?:sk-|ghp_|aiza)[a-z0-9_-]{12,}");
    private static final Pattern LOCAL_DATA = Pattern.compile(
            "\\b(?:phone number|so dien thoai|tin nhan|danh ba|thong bao cua|lich su cuoc goi"
                    + "|dia chi nha rieng|home address|gan toi|near me|nguoi nhan cua toi)\\b");

    private static String normalize(CharSequence text) {
        String value = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return CommandParser.foldAccents(value);
    }

    private static boolean matches(String original, boolean forSearch) {
        if (IDENTIFIER.matcher(original).find()) return true;
        String words = SEPARATORS.matcher(original).replaceAll(" ").trim();
        if (forSearch && (original.contains("@") || words.isEmpty() || original.contains("http://") || original.contains("https://")
                || LOCAL_DATA.matcher(words).find())) return true;
        return CREDENTIALS.matcher(words).find() || FINANCIAL.matcher(words).find()
                || PERSONAL.matcher(words).find() || LONG_DIGITS.matcher(original).find()
                || SPOKEN_DIGITS.matcher(words).find()
                || (CODE_LABEL.matcher(words).find() && CODE_DIGITS.matcher(words).find());
    }

    private static boolean containsPrivateData(CharSequence text, boolean forSearch) {
        String normalized = normalize(text);
        // Zero-width characters can appear inside a word or between words.
        var format = FORMATTING.matcher(normalized);
        if (!format.find()) return matches(normalized, forSearch);
        return matches(format.replaceAll(""), forSearch) || matches(normalized, forSearch);
    }

    static boolean protectedContent(CharSequence text) {
        if (text == null || text.length() == 0) return false;
        return text.length() > 8192 || containsPrivateData(text, false);
    }

    static boolean privateQuery(String text) {
        return text == null || text.length() > 1000 || containsPrivateData(text, true);
    }
}

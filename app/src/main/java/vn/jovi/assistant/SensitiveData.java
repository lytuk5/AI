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
    // Include zero and visually similar Greek and Cyrillic letters in OTP labels.
    static final String OTP_LABEL = "[o0\u03bf\u043e] ?[t\u03c4\u0442] ?[p\u03c1\u0440]";
    private static final Pattern OTP = Pattern.compile(
            "(?:^| )" + OTP_LABEL + "(?:[a-z]*\\p{Nd}[a-z\\p{Nd}]*)?(?: |$)");
    private static final Pattern CITY_PREFIX = Pattern.compile(
            "(?<![\\p{L}\\p{N}])o +(?=tp(?: +|\\. *)(?:hcm|ho +chi +minh|ha +noi|da +nang|hue"
                    + "|can +tho|hai +phong|thu +duc|da +lat|bien +hoa|vung +tau|nha +trang)(?![\\p{L}\\p{N}]))");
    private static final Pattern CREDENTIALS = Pattern.compile(
            "\\b(?:password|passcode|passphrase|verification|one ?time(?: password| code)?"
                    + "|(?:security|activation|login|verification|authentication|confirmation|recovery|payment"
                    + "|access|your) code|my pin|pass word|pass code|refresh token|session token|client secret|two factor|authenticator|api ?key|secret key|seed phrase"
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
    // Network requests use the same six-digit threshold as the server. On-device
    // displays also contain times, dates and weather measurements.
    private static final String GROUPED_DIGIT = "[\\s\\p{Z}().,_/:\\-–—]*\\p{Nd}";
    private static final Pattern NETWORK_DIGITS = Pattern.compile("\\p{Nd}(?:" + GROUPED_DIGIT + "){5}");
    private static final Pattern GROUPED_PHONE = Pattern.compile("\\p{Nd}(?:" + GROUPED_DIGIT + "){8}");
    private static final Pattern SPOKEN_DIGITS = Pattern.compile(
            "\\b(?:khong|mot|hai|ba|bon|tu|nam|sau|bay|tam|chin|zero|one|two|three|four|five|six|seven"
                    + "|eight|nine)(?: (?:khong|mot|hai|ba|bon|tu|nam|sau|bay|tam|chin|zero|one|two|three|four"
                    + "|five|six|seven|eight|nine)){5}\\b");
    private static final Pattern IDENTIFIER = Pattern.compile(
            "[\\p{L}\\p{N}_.+-]@[\\p{L}\\p{N}]|\\b(?:sk-|gh[pousr]_|github_pat_|aiza|aq[.]ab|xox[baprs]-|akia|eyj)[a-z0-9_-]{12,}");
    private static final Pattern PRIVATE_QUERY = Pattern.compile(
            "[\\p{Cs}\\p{Cc}\u2028\u2029\u202a-\u202e\u2066-\u2069]|\\b(?:bearer\\s+\\S{8,}"
                    + "|(?:token|secret|sessionid|authorization)\\s*[:=]\\s*\\S+|(?:ftp|file|content)://)");
    private static final Pattern LOCAL_DATA = Pattern.compile(
            "\\b(?:my passport|my social security|so ho chieu|ma so thue ca nhan|ma sinh vien cua toi|phone number|so dien thoai|tin nhan|danh ba|thong bao cua|lich su cuoc goi"
                    + "|dia chi nha rieng|home address|gan toi|near me|nguoi nhan cua toi|noi toi o|noi minh o|ten cua toi|ten cua minh|toi ten la|minh ten la"
                    + "|my name|my date of birth|my birthday|my id|my diagnosis|my medical records|my prescriptions|my medications"
                    + "|ngay sinh cua toi|ngay sinh cua minh|ho so benh an|benh an cua toi|don thuoc cua toi|so bao hiem xa hoi|vi tri cua toi)\\b");

    private static String normalize(CharSequence text) {
        String value = Normalizer.normalize(text, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return CommandParser.foldAccents(value);
    }

    private static boolean containsOtp(String original, String words) {
        if (!OTP.matcher(words).find()) return false;
        if (CODE_LABEL.matcher(words).find() || CODE_DIGITS.matcher(words).find()) return true;
        // Accent folding turns “ở TP.HCM” into “o tp hcm”. Only ignore the preposition
        // before a known city. Recheck for other OTP labels without altering any other filter.
        var city = CITY_PREFIX.matcher(original);
        return !city.find() || OTP.matcher(SEPARATORS.matcher(city.replaceAll("")).replaceAll(" ")).find();
    }

    private static boolean matches(String original, boolean forSearch, Pattern digits) {
        if (IDENTIFIER.matcher(original).find()) return true;
        String words = SEPARATORS.matcher(original).replaceAll(" ").trim();
        if (forSearch && (PRIVATE_QUERY.matcher(original).find() || original.contains("@") || words.isEmpty() || original.contains("http://") || original.contains("https://")
                || LOCAL_DATA.matcher(words).find())) return true;
        return containsOtp(original, words) || CREDENTIALS.matcher(words).find() || FINANCIAL.matcher(words).find()
                || PERSONAL.matcher(words).find() || digits.matcher(original).find()
                || (digits == LONG_DIGITS && GROUPED_PHONE.matcher(original).find())
                || SPOKEN_DIGITS.matcher(words).find()
                || (CODE_LABEL.matcher(words).find() && CODE_DIGITS.matcher(words).find());
    }

    private static boolean containsPrivateData(CharSequence text, boolean forSearch, Pattern digits) {
        String normalized = normalize(text);
        // Zero-width characters can appear inside a word or between words.
        var format = FORMATTING.matcher(normalized);
        if (!format.find()) return matches(normalized, forSearch, digits);
        return matches(format.replaceAll(""), forSearch, digits) || matches(normalized, forSearch, digits);
    }

    static boolean protectedContent(CharSequence text) {
        if (text == null || text.length() == 0) return false;
        return text.length() > 8192 || containsPrivateData(text, false, LONG_DIGITS);
    }

    // Provider prose may span several paragraphs. User input still has the strict query limit.
    static boolean privateAnswer(String text) {
        return text == null || text.length() > 3200 ||
                containsPrivateData(text.replace('\n', ' ').replace('\r', ' '), true, LONG_DIGITS);
    }

    static boolean privateQuery(String text) {
        return text == null || text.length() > 1000 || containsPrivateData(text, true, NETWORK_DIGITS);
    }
}

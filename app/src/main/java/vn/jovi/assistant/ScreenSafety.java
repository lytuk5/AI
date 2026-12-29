package vn.jovi.assistant;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Pure checks shared by screen commands and the media overlay. */
final class ScreenSafety {
    private ScreenSafety() {}

    /** A screen-specific command is valid only in the original app/window for a short time. */
    record Window(int id, String packageName, long startedAt) {
        boolean matches(int requestedId, int current, String currentPackage, long now) {
            return id == requestedId && now >= startedAt && now - startedAt < 60_000L
                    && sameWindow(id, packageName, current, currentPackage);
        }
    }

    private static final Pattern WORD_BREAK = Pattern.compile(
            "(?<=[\\p{Ll}\\d])(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})");
    private static final Pattern SEPARATORS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}]+");
    private static final Pattern FORMATTING = Pattern.compile("\\p{Cf}");
    private static final Pattern SECRET_DIGITS = Pattern.compile(
            "(?<!\\d)(?:[0-9]{6}|[0-9]{8}|[0-9](?: ?[0-9]){12,18})(?!\\d)");
    private static final Pattern SENSITIVE = Pattern.compile(
            "\\b(?:password|passcode|passphrase|otp|pin|verification code|security code|recovery code"
                    + "|one time (?:code|password)|two factor|authenticator|credit card|card number|cvv|cvc|private key"
                    + "|api key|client secret|secret key|(?:auth|access|refresh|session|id) token|session id|recovery phrase"
                    + "|cum tu khoi phuc|khoa rieng tu|ma du phong|ma mo khoa"
                    + "|bank|banking|bank account|routing number|account number|payment details|seed phrase"
                    + "|[a-z]+bank(?:ing)?|vietinbank|bidv|vcb|vnpay|zalopay|momo|paypal"
                    + "|mat khau|ma pin|ma otp|ma xac (?:thuc|minh)|ma khoi phuc|ma bao mat|so the"
                    + "|ngan hang|the tin dung|so tai khoan|chuyen tien|vi dien tu|khoa bi mat)\\b");
    private static final Pattern RESTRICTED_CLICK = Pattern.compile(
            "(?<![\\p{L}\\p{M}\\p{N}])(?:send|purchase|buy|delete|remove|confirm|submit|pay|checkout|place order|order now"
                    + "|transfer|authorize|authorise|approve|accept|allow|grant|enable|install"
                    + "|gửi|mua|xóa|xoá|xác nhận|nộp|thanh toán|đặt (?:hàng|mua)|chuyển tiền"
                    + "|ủy quyền|uỷ quyền|phê duyệt|chấp thuận|chấp nhận|cho phép|cấp quyền|bật|cài đặt"
                    + "|answer|reject|decline|hang up|end call|pick up|unblock|block number"
                    + "|nghe máy|nhấc máy|từ chối|gác máy|ngắt máy|chặn số|bỏ chặn"
                    + "|nghe may|nhac may|tu choi|gac may|ngat may|chan so|bo chan"
                    + "|call|dial|redial|reply|forward message|sendmessage|sendbutton"
                    + "|gọi|quay số|trả lời|chuyển tiếp|gui|goi|tra loi|quay so"
                    + "|xac nhan|thanh toan|dat hang|chuyen tien|cho phep|cap quyen"
                    + "|log ?in|sign ?in|log ?out|sign ?out|create account|add account|manage account|register"
                    + "|đăng nhập|đăng ký|đăng xuất|tài khoản|dang nhap|dang ky|dang xuat|tai khoan"
                    + "|xoa|duyet|phê duyệt|phe duyet|cai dat|uy quyen|bat|chap nhan"
                    + "|đồng ý|dong y|tiếp tục|tiep tuc|accept|ok|yes|agree|continue|proceed"
                    + "|permission|permissions|quyền|quyen|share|chia sẻ|chia se|reset|erase|uninstall"
                    + "|subscribe|start trial|donate|withdraw|payment|nạp tiền|rút tiền|nap tien|rut tien"
                    + "|download|tải xuống|tai xuong|gỡ cài đặt|go cai dat)(?![\\p{L}\\p{M}\\p{N}])");
    private static final Pattern CALL_HISTORY = Pattern.compile(
            "(?:(?:cuộc gọi|cuoc goi)(?: nhỡ| nho)?|(?:nhật ký|lịch sử) cuộc gọi"
                    + "|call (?:log|history)|calls)(?: tab| list)?");
    // Mixed diacritics are common in Android labels. Avoid folding "Gợi ý" to the verb "gọi".
    private static final Pattern RESTRICTED_FOLDED = Pattern.compile(
            "\\b(?:xac nhan|dong y|tiep tuc|cho phep|cap quyen|phe duyet|chap nhan|chap thuan|uy quyen"
                    + "|dang nhap|dang ky|dang xuat|thanh toan|dat hang|chuyen tien|chia se|tra loi"
                    + "|nap tien|rut tien|go cai dat|cai dat|xoa|huy tai khoan|khoi phuc cai dat goc"
                    + "|dang bai|dang ngay|cong khai|xac thuc|xac minh|ky ten|lien ket tai khoan"
                    + "|publish|post now|submit order|confirm order|verify|authenticate|permanently delete"
                    + "|factory reset|link account|unlink|allow access|agree and continue)\\b");
    private static final Pattern POSITIVE_BUTTON = Pattern.compile(
            "(?:button1|(?:dialog )?positive(?: button)?|(?:btn|button) positive|button ok|btn ok)");
    // Resource names with no word breaks and controls letter-spaced for display.
    // Match the whole control to keep unrelated labels such as "Sender" and "Call history".
    private static final Pattern COMPACT_ACTION = Pattern.compile(
            "(?:btn|button|action|dialog|menu|fab)?(?:send(?:message|sms)?|reply|call|dial|pay|checkout"
                    + "|approve|confirm|allow|accept|submit|purchase|delete|authorize|grantpermission|transfer"
                    + "|guitinnhan|gui|goi|traloi|xacnhan|chophep|dongy|thanhtoan|chuyentien|xoa|dathang)"
                    + "(?:now|btn|button|action|icon)?");

    static boolean sameWindow(int expected, String expectedPackage, int current, String currentPackage) {
        return expected >= 0 && expected == current && expectedPackage != null
                && !expectedPackage.isEmpty() && expectedPackage.equals(currentPackage);
    }

    private static String words(CharSequence text) {
        if (text == null) return "";
        String normalized = FORMATTING.matcher(Normalizer.normalize(text, Normalizer.Form.NFKC)).replaceAll("");
        return SEPARATORS.matcher(WORD_BREAK.matcher(normalized).replaceAll(" "))
                .replaceAll(" ").trim().toLowerCase(Locale.ROOT);
    }

    private static String localId(String resourceName) {
        // Only the local ID describes this control. A package name can itself contain "call" or "send".
        return resourceName == null ? "" : resourceName.substring(resourceName.lastIndexOf('/') + 1);
    }

    static String resourceWords(String resourceName) {
        return words(localId(resourceName));
    }

    static boolean sensitiveText(CharSequence text) {
        if (text == null || text.length() == 0) return false;
        if (text.length() > 8192 || SensitiveData.protectedContent(text)) return true;
        String folded = CommandParser.foldAccents(words(text));
        return AppPolicy.paymentBrand(folded) || SENSITIVE.matcher(folded).find() || SECRET_DIGITS.matcher(folded).find()
                || SENSITIVE.matcher(CommandParser.foldAccents(text.toString().toLowerCase(Locale.ROOT))).find();
    }

    static boolean restrictedClick(CharSequence text) {
        if (text != null && text.length() > 8192) return true;
        String value = words(text);
        String folded = CommandParser.foldAccents(value);
        return sensitiveText(text) || (!CALL_HISTORY.matcher(value).matches() && (RESTRICTED_CLICK.matcher(value).find()
                || RESTRICTED_FOLDED.matcher(folded).find()
                || COMPACT_ACTION.matcher(folded.replace(" ", "")).matches()
                || (text != null && RESTRICTED_CLICK.matcher(text.toString().toLowerCase(Locale.ROOT)).find())));
    }

    static boolean restrictedNode(CharSequence text, CharSequence description, String resourceName) {
        return restrictedClick(text) || restrictedClick(description) || restrictedClick(localId(resourceName))
                || POSITIVE_BUTTON.matcher(resourceWords(resourceName)).matches();
    }
}

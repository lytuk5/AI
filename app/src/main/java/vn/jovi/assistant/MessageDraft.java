package vn.jovi.assistant;

import java.util.Locale;
import java.util.regex.Pattern;

/** Parses a single destination. Sending requires a separate, explicit confirmation. */
record MessageDraft(Channel channel, String recipient, String body) {
    @Override public String toString() { return "MessageDraft[" + channel + ", redacted]"; }

    enum Channel {
        SMS("SMS", null),
        ZALO("Zalo", "com.zing.zalo"),
        MESSENGER("Messenger", "com.facebook.orca"),
        WHATSAPP("WhatsApp", "com.whatsapp"),
        TELEGRAM("Telegram", "org.telegram.messenger"),
        SIGNAL("Signal", "org.thoughtcrime.securesms"),
        VIBER("Viber", "com.viber.voip");

        final String label;
        final String packageName;

        Channel(String label, String packageName) {
            this.label = label;
            this.packageName = packageName;
        }
    }

    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String APPS = "zalo|za lo|gia lo|messenger|mess|whatsapp|whats app|telegram|signal|viber";
    private static final String VIA = "(?:trên|tren|qua|bằng|bang|via|on|using)";
    private static final String TO = "(?:cho|đến|den|to)";
    private static final Pattern OPEN_CHAT = Pattern.compile(
            "^(?:mở|mo|vào|vao|open) (?:ứng dụng |ung dung |the app )?(" + APPS + ")"
                    + "(?:, *(?:(?:rồi|roi|và|va|and|then) )?| (?:rồi|roi|và|va|and|then) )", FLAGS);
    private static final Pattern START = Pattern.compile(
            "^(?:nhắn(?: tin)?|nhan tin|nhan(?= (?:" + TO + "|" + VIA + "|" + APPS + ")(?: |$))|"
                    + "(?:soạn|gửi|soan|gui) (?:một |mot )?(?:tin(?: nhắn| nhan)?|sms)|"
                    + "(?:(?:compose|send) (?:a )?)?(?:text(?: message)?|message|sms))"
                    + "(?=[ ,.?!:]|$)[ ,.?!:]*", FLAGS);
    private static final Pattern BODY = Pattern.compile(
            " *: *|(?:^|[, ]+)(?:nội dung(?: là)?|noi dung(?: la)?|là|la|saying)(?:[ ,:]+|$)", FLAGS);
    private static final Pattern APP_FIRST = Pattern.compile(
            "^(?:" + VIA + " )?(" + APPS + ")(?: " + TO + " (.+))?$", FLAGS);
    private static final Pattern APP_LAST = Pattern.compile(
            "^(.+?) " + VIA + " (" + APPS + ")$", FLAGS);
    private static final Pattern CHAT_APP = Pattern.compile(
            "(?<![\\p{L}\\p{N}])(?:" + APPS + "|wechat|skype|facebook|instagram|tiktok|facetime)(?![\\p{L}\\p{N}])", FLAGS);
    private static final Pattern CHANNEL_HINT = Pattern.compile("(?:^|[ ,])" + VIA + "(?=[ ,.:!?]|$)", FLAGS);
    private static final Pattern TRAILING_APP = Pattern.compile("(?:^| )" + VIA + " (?:" + APPS + ")[.!?]*$", FLAGS);
    private static final Pattern SMS_REQUEST = Pattern.compile("(?:^| )sms(?: |$)", FLAGS);
    private static final Pattern AMBIGUOUS = Pattern.compile(
            "(?:^| )(?:và|va|and|hoặc|hoac|or|rồi|roi|then|cho|to|sms)(?: |$)|[;,#*?&/]", FLAGS);
    private static final Pattern HIDDEN = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]");
    private static final Pattern RECIPIENT_EDIT = Pattern.compile(
            "^(?:(?:đổi|doi|sửa|sua|thay) (?:người nhận|nguoi nhan|số điện thoại|so dien thoai)"
                    + "(?: (?:thành|thanh|sang|là|la))?|change (?:the )?recipient(?: to)?)(?:[ :]+(.*))?$", FLAGS);
    private static final Pattern BODY_EDIT = Pattern.compile(
            "^(?:(?:sửa|sua|đổi|doi)(?: (?:nội dung|noi dung|tin nhắn|tin nhan))? (?:thành|thanh|là|la)"
                    + "|(?:nội dung|noi dung)(?: là| la)?|(?:change|edit)(?: (?:the )?message)? to)"
                    + "(?:[ :]+(.*))?$", FLAGS);

    static MessageDraft parse(String phrase) {
        String original = CommandParser.stripWakeWord(phrase);
        var open = OPEN_CHAT.matcher(original);
        Channel requested = null;
        if (open.find()) {
            requested = channel(open.group(1));
            original = original.substring(open.end());
        }
        var start = START.matcher(original);
        if (!start.find()) return null;
        String rest = original.substring(start.end());
        var separator = BODY.matcher(rest);
        String body = "";
        if (separator.find()) {
            body = rest.substring(separator.end()).trim();
            rest = rest.substring(0, separator.start());
        }
        String target = rest.replaceFirst("[ ,.?!:]+$", "").trim();
        // An explicit SMS keyword conflicts with any named third-party app. Leave the
        // unresolved channel in the recipient so ambiguousChannel() rejects the request.
        if (requested != null) {
            if (SMS_REQUEST.matcher(start.group().trim()).find() || hasAppHint(target)
                    || TRAILING_APP.matcher(body).find()) return null;
            return new MessageDraft(requested, recipientName(target), body);
        }
        if (SMS_REQUEST.matcher(start.group().trim()).find() && hasAppHint(target)) {
            return new MessageDraft(Channel.SMS, target, body);
        }
        var first = APP_FIRST.matcher(target);
        if (first.matches()) return new MessageDraft(channel(first.group(1)),
                first.group(2) == null ? "" : first.group(2), body);
        var last = APP_LAST.matcher(target);
        if (last.matches()) return new MessageDraft(channel(last.group(2)), recipientName(last.group(1)), body);
        return new MessageDraft(Channel.SMS, recipientName(target), body);
    }

    private static Channel channel(String app) {
        String compact = app.replace(" ", "");
        if ("gialo".equalsIgnoreCase(compact)) return Channel.ZALO;
        if ("mess".equalsIgnoreCase(compact)) return Channel.MESSENGER;
        for (Channel candidate : Channel.values()) {
            if (candidate.name().equalsIgnoreCase(compact)) return candidate;
        }
        throw new IllegalArgumentException("Unrecognized chat app");
    }

    static String recipientName(String target) {
        return target.replaceFirst("(?iu)^(?:" + TO + "(?: |$))?(?:(?:số(?: điện thoại)?|so(?: dien thoai)?|number)(?: |$))?", "");
    }

    static boolean namesChatApp(String target) {
        return CHAT_APP.matcher(target).find();
    }

    static boolean hasAppHint(String target) {
        return CHANNEL_HINT.matcher(target).find() || namesChatApp(target);
    }

    boolean ambiguousChannel() {
        return hasAppHint(recipient) || (channel == Channel.SMS && TRAILING_APP.matcher(body).find());
    }

    record Edit(boolean recipient, String value) {
        @Override public String toString() { return "Edit[redacted]"; }
        MessageDraft applyTo(MessageDraft draft) {
            return recipient ? new MessageDraft(draft.channel, recipientName(value), draft.body)
                    : new MessageDraft(draft.channel, draft.recipient, value);
        }
    }

    static Edit edit(String answer) {
        String phrase = CommandParser.stripWakeWord(answer);
        var recipient = RECIPIENT_EDIT.matcher(phrase);
        if (recipient.matches()) return new Edit(true, recipient.group(1) == null ? "" : recipient.group(1).trim());
        var body = BODY_EDIT.matcher(phrase);
        if (body.matches()) return new Edit(false, body.group(1) == null ? "" : body.group(1).trim());
        return null;
    }

    static boolean validName(String name) {
        return name != null && !name.trim().isEmpty() && name.length() <= 80 && !HIDDEN.matcher(name).find()
                && !hasAppHint(name) && !AMBIGUOUS.matcher(name).find() && !name.matches(".*[+0-9].*");
    }

    // Convert only complete sequences of single digits. Never dial USSD, extensions or lists.
    static String phone(String spoken) {
        if (spoken == null || spoken.length() > 160 || HIDDEN.matcher(spoken).find()
                || CallInput.multipleNumbers(spoken)) return null;
        var digits = new StringBuilder();
        for (String part : spoken.toLowerCase(Locale.ROOT).replaceAll("[().-]", " ").trim().split("\\s+")) {
            digits.append(switch (part) {
                case "không", "zero", "oh" -> "0";
                case "một", "one" -> "1";
                case "hai", "two" -> "2";
                case "ba", "three" -> "3";
                case "bốn", "tư", "four" -> "4";
                case "năm", "lăm", "five" -> "5";
                case "sáu", "six" -> "6";
                case "bảy", "bẩy", "seven" -> "7";
                case "tám", "eight" -> "8";
                case "chín", "nine" -> "9";
                case "cộng", "plus" -> "+";
                default -> part;
            });
        }
        String number = digits.toString();
        return !CallInput.numeric(number).isEmpty() ? number : null;
    }

    static boolean confirmsDraft(String command) {
        return switch (CommandParser.foldAccents(command)) {
            case "mo ban nhap", "mo nhap", "open draft", "open the draft" -> true;
            default -> false;
        };
    }

    static boolean confirmsSend(String command) {
        return switch (CommandParser.foldAccents(command)) {
            case "gui di", "gui sms", "send it", "send sms" -> true;
            default -> false;
        };
    }

    static boolean validBody(String body) {
        return body != null && !body.trim().isEmpty() && body.length() <= 180 && !HIDDEN.matcher(body).find();
    }
}

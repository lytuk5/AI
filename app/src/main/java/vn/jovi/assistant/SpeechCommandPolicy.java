package vn.jovi.assistant;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/** Conservative checks for final speech hypotheses, never dictated drafts or previews. */
final class SpeechCommandPolicy {
    // Leave time for the recorder, dispatch and rendering inside a two-second turn.
    static final long PAUSE_MS = 1700L;
    private static final Pattern NEGATIVE = Pattern.compile(
            "^(?:(?:vui long|lam on|hay|please) )?(?:dung|khong|huy|do not|don['’]t|never|cancel|stop)(?: |$)");
    private static final Pattern SENSITIVE_ACTION = Pattern.compile(
            "\\b(?:goi|gui|nhan tin|xoa|chuyen tien|xac nhan|dong y|call|send|delete|confirm)\\b");
    private static final Pattern OPPOSITES = Pattern.compile(
            "^(?:(?:vui long|lam on|hay|ban oi|ban co the|co the) )?(bat|tat|mo|dong|tang|giam) (.+)$");
    // Match the accented transcript before folding: “thời tiết” is not
    // “thôi”, and “ứng dụng” does not contain a request to stop.
    private static final Pattern CAUTION = Pattern.compile(
            "(?:^|[ ,])(?:đừng|dừng|chớ|không|khong|hủy|huỷ|huy|thôi|thoi|bỏ qua|bo qua|khoan|khỏi|khoi|ngưng|ngung|hông|hổng|hong|nói nhầm|noi nham"
            + "|cancel|stop|do not|don['’]t|never)(?:[ ,]|$)");

    // Each token must exist in the packaged Vietnamese vocabulary. [unk] and the
    // negative examples prevent a constrained match from always becoming an action.
    static final List<String> HINTS = Arrays.asList(
            "mở giúp mình đồng hồ", "bật đèn pin", "tắt đèn pin", "hẹn giờ hai phút", "đặt báo thức",
            "thời tiết hôm nay", "pin còn bao nhiêu", "mấy giờ rồi", "bây giờ là mấy giờ",
            "hôm nay là thứ mấy", "máy ảnh", "đồng hồ", "mở ứng dụng", "vào ứng dụng",
            "mở", "mở giùm tôi", "youtube", "iu túp", "du túp", "tích tóc", "tin nhắn", "gia lô",
            "messenger", "một hai ba bốn năm sáu bảy tám chín mười", "mười lăm ba mươi", "giây phút giờ",
            "đừng không thôi hủy", "gọi nhắn gửi nhắc", "[unk]");
    private static final Pattern REVIEWABLE = Pattern.compile(
            "(?:mở|vào)(?: ứng dụng| giúp mình| giùm tôi)? (?:đồng hồ|máy ảnh|youtube|iu túp|du túp|tích tóc|gia lô|messenger|tin nhắn)"
                    + "|(?:bật|tắt) đèn pin|thời tiết hôm nay|pin còn bao nhiêu|(?:bây giờ là )?mấy giờ(?: rồi)?"
                    + "|hôm nay là thứ mấy|hẹn giờ (?:một|hai|ba|bốn|năm|sáu|bảy|tám|chín|mười|mười lăm|ba mươi) (?:phút|giây|giờ)");
    private static final Pattern PROTECTED = Pattern.compile(
            "(?:^| )(?:đừng|dừng|không|hủy|huỷ|thôi|gọi|nhắn|gửi|nhắc|xác nhận|đồng ý|đọc|tìm|hiện|viết|ghi|\\d+)(?: |$)");
    private static final Pattern ACTION = Pattern.compile("^(?:mở|vào|bật|tắt|hẹn|đặt|dừng|tăng|giảm) .+");

    private static final Pattern BATTERY_QUESTION = Pattern.compile(
            "(?:(?:cho (?:mình|tôi|tui) (?:hỏi|biết)|kiểm tra|xem) )?"
            + "(?:(?:(?:điện thoại|máy)(?: (?:của )?(?:tôi|mình))? )?còn (?:bao nhiêu|mấy) phần trăm tin"
            + "|tin(?: điện thoại| máy)? còn (?:bao nhiêu(?: phần trăm)?|mấy phần trăm))"
            + "(?: rồi)?(?: vậy| nhỉ| ạ)?");
    private static final Pattern FLASHLIGHT = Pattern.compile(
            "((?:bật|tắt) đèn)(?: tin| pi)?"
            + "((?: (?:giúp|giùm|dùm|cho) (?:mình|tôi|tui|tớ|em|anh|chị))?(?: đi| với)?(?: nhé| nha)?)");

    static boolean localQuestion(String phrase) {
        if (phrase == null || phrase.isEmpty() || phrase.length() > 160) return false;
        // Use the same whole-question matcher as the action router. It only
        // yields time, date, battery, volume, identity and help responses.
        String request = CommandParser.command(normalizeDevicePhrase(phrase));
        return !CAUTION.matcher(request).find() && SpokenQuestions.match(CommandParser.foldAccents(request)) != null;
    }

    private SpeechCommandPolicy() {}

    // Only standalone phone questions and flashlight controls. Do not rewrite
    // words inside messages, app names, destinations, or negated requests.
    static String normalizeDevicePhrase(String text) {
        if (text == null || text.length() > 160) return text;
        // Repair just the missing or misheard noun. Preserve the user's words
        // in the preview, review field and history. Only the router shortens them.
        String spoken = Normalizer.normalize(text, Normalizer.Form.NFC);
        var torch = FLASHLIGHT.matcher(spoken);
        if (torch.matches()) return torch.group(1) + " pin" + torch.group(2);
        if (BATTERY_QUESTION.matcher(spoken).matches()) return spoken.replace("tin", "pin");
        return text;
    }

    // Two independent, open-vocabulary recognizers. Never resolve a conflicting
    // action or a possible negation by silently picking the more fluent transcript.
    static boolean reviewDisagreement(String primary, String alternate) {
        String top = folded(primary);
        String other = folded(alternate);
        if (CommandParser.isCancel(CommandParser.command(primary))) return false;
        if (ambiguousRequest(primary, alternate)) return true;
        if (top.equals(other)) return false;
        var a = OPPOSITES.matcher(top);
        var b = OPPOSITES.matcher(other);
        if (a.matches() && b.matches()) {
            return !a.group(1).equals(b.group(1));
        }
        return false;
    }

    // This is only an editable suggestion. Never replace clear commands, negations,
    // names, phone numbers or a user's answer to a pending confirmation.
    static boolean shouldReview(String text, double[] scores, String candidate, double[] hintScores) {
        if (text == null || text.trim().isEmpty() || candidate == null || text.equals(candidate)
                || !REVIEWABLE.matcher(candidate).matches() || hintScores == null
                || hintScores.length != candidate.split(" ").length) return false;
        // The packaged Vosk Vietnamese model emits diacritics. Keep them when
        // distinguishing e.g. “mộ” from “mở”, “dung” from “đừng” and “thời” from “thôi”.
        String original = CommandParser.command(text);
        if (CommandParser.isCancel(original) || NEGATIVE.matcher(folded(original)).find()
                || PROTECTED.matcher(original).find() || CAUTION.matcher(original).find()
                || text.contains("[unk]") || original.split(" ").length > hintScores.length + 1) return false;
        boolean incomplete = OfflineVoiceInput.mayUseOpenGrammar(text);
        if ((ACTION.matcher(original).matches() && !incomplete)
                || (incomplete && !candidate.startsWith(text + " "))) return false;
        double total = 0;
        for (double score : hintScores) {
            if (!(score >= .60 && score <= 1)) return false;
            total += score;
        }
        if (total / hintScores.length < .85) return false;
        // Require word overlap, or an especially weak primary result. Otherwise
        // preserve free-form questions even when the constrained decoder is certain.
        var tokens = Arrays.asList(folded(original).split(" "));
        for (String word : folded(candidate).split(" ")) {
            if (tokens.contains(word)) return true;
        }
        if (scores == null || scores.length == 0) return false;
        double primary = 0;
        for (double score : scores) {
            if (!(score >= 0 && score <= 1)) return false;
            primary += score;
        }
        return primary / scores.length < .55;
    }

    // In Vosk's free-form decoder, low-confidence filler words are normal. Only
    // reject a weak utterance as a whole or very weak evidence for the first word.
    static boolean reliable(String text, double[] scores) {
        if (text == null || text.trim().isEmpty() || text.contains("[unk]")) return false;
        if (CommandParser.isCancel(CommandParser.command(text))) return true;
        if (scores == null || scores.length == 0 || scores[0] < .20) return false;
        double total = 0;
        for (double score : scores) {
            if (!(score >= 0 && score <= 1)) return false;
            total += score;
        }
        return total / scores.length >= .45;
    }

    // Keep the provider's first choice. When two similarly ranked results would
    // reverse a command, ask the user to repeat instead of selecting either action.
    static boolean conflictingAlternative(List<String> options, float[] scores, int first) {
        if (scores[first] < 0 || CommandParser.isCancel(CommandParser.command(options.get(first)))) return false;
        String top = folded(options.get(first));
        if (NEGATIVE.matcher(top).find() && !CommandSession.Confirmation.accepts(options.get(first))) return false;
        var action = OPPOSITES.matcher(top);
        for (int i = first + 1; i < Math.min(options.size(), scores.length); i++) {
            if (!(scores[i] >= .35f && scores[i] <= 1f && scores[i] >= scores[first] - .10f)) continue;
            if (options.get(i) == null) continue;
            String other = folded(options.get(i));
            if (ambiguousRequest(options.get(first), options.get(i))) return true;
            var alternative = OPPOSITES.matcher(other);
            if (!top.equals(other) && action.matches() && alternative.matches()
                    && !action.group(1).equals(alternative.group(1))
                    && action.group(2).equals(alternative.group(2))) return true;
        }
        return false;
    }

    private static boolean caution(String phrase) {
        String command = CommandParser.command(phrase);
        // An unaccented “dung” inside a transcription can be part of a
        // name or Vosk's rendering of “ứng dụng”. Keep the leading stop cue.
        return CAUTION.matcher(command).find() || NEGATIVE.matcher(CommandParser.foldAccents(command)).find()
                || CommandParser.isCancel(command);
    }

    // Compare the original words before folding. “Gọi Hà” and “gọi Hạ”
    // are different recipients, and “bảy giờ” and “bây giờ” are different times.
    private static boolean ambiguousRequest(String first, String second) {
        String a = CommandParser.command(first);
        String b = CommandParser.command(second);
        if (a.equals(b)) return CommandSession.Confirmation.questionForm(first)
                != CommandSession.Confirmation.questionForm(second) && (CommandSession.Confirmation.accepts(a)
                || Communication.confirmsSms(a) || Communication.confirms(false, a) || AppCommands.opensApp(a));
        if (caution(b) || CommandSession.Confirmation.accepts(a)
                || SENSITIVE_ACTION.matcher(CommandParser.foldAccents(a)).find()
                || a.startsWith("nhắn ") || a.startsWith("nhan ")) return true;
        if (a.isEmpty() || b.isEmpty() || a.length() > 160 || b.length() > 160) return false;
        a = spokenCore(a, first.contains("?"));
        b = spokenCore(b, second.contains("?"));
        if (ClockInput.handles(a) && ClockInput.handles(b)) {
            // A missing or unparseable date must not silently outrank a
            // complete alarm. Equivalent durations still compare equal.
            return ClockInput.timerSeconds(a) != ClockInput.timerSeconds(b)
                    || !java.util.Objects.equals(ClockInput.requestedAlarm(a), ClockInput.requestedAlarm(b));
        }
        var left = DeviceInput.parse(a);
        var right = DeviceInput.parse(b);
        if (left != null && right != null) return !left.equals(right);
        if ((left != null && ClockInput.valid(b)) || (right != null && ClockInput.valid(a))) return true;
        // App launches can skip confirmation. Compare only two complete launches,
        // using the same courtesy and alias rules as the launcher.
        String target = launchTarget(a);
        if (target == null) return false;
        if (right != null || ClockInput.valid(b)) return true;
        String alternative = launchTarget(b);
        return alternative != null && !target.equals(alternative);
    }

    private static String launchTarget(String phrase) {
        String launch = AppNames.polite(phrase);
        if (!CommandSession.simpleLaunch(launch)) return null;
        String label = AppCommands.label(CommandParser.appCommand(launch));
        String alias = AppNames.alias(label);
        return AppPolicy.foldLabel(alias.isEmpty() ? label : alias);
    }

    private static String spokenCore(String raw, boolean question) {
        String phrase = normalizeDevicePhrase(raw);
        String core = SpokenActions.match(phrase, question);
        return core == null ? phrase : core;
    }

    private static String folded(String phrase) {
        return CommandParser.foldAccents(CommandParser.command(phrase));
    }
}

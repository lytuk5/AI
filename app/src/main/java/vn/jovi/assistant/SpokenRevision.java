package vn.jovi.assistant;

import java.util.Collections;
import java.util.regex.Pattern;

/** Handle hesitation and one explicit correction on a fresh, complete foreground request. */
final class SpokenRevision {
    private SpokenRevision() {}

    private static final String MEAN = "y " + SpokenActions.ME + " la";
    private static final String PAUSE = "[, .…]+";
    private static final Pattern EDIT = Pattern.compile(PAUSE
            + "(?:(?:a khong|a hong|a thoi)(?:" + PAUSE + MEAN + ")?|a nham|ay nham"
            + "|(?:a )?(?:" + SpokenActions.ME + " )?noi nham|nham roi|(?:a )?(" + MEAN + ")"
            + "|i mean|no instead)(?:" + PAUSE + "|$)");
    private static final Pattern UNCERTAIN = Pattern.compile("(?:^|[, ])(?:hay|có thể|co the)[, ]");
    private static final Pattern VERB = Pattern.compile(SpokenActions.PREFIX
            + "(mo|vao|open|bat|tat|tang|giam|ha|van|chinh) ");
    private static final Pattern OPEN_LABEL = Pattern.compile(
            "(?:" + SpokenActions.HELP + " )?(?:(?:ung dung|app) )?"
            + "([a-z]+(?: [a-z]+){0,3}?)" + SpokenActions.SUFFIX + "(?: please)?");
    private static final Pattern DOUBT = Pattern.compile(
            "\\b(?:khong|hong|khoan|huy|thoi(?! tiet\\b)|nham|dung lai|dung mo|hay la|hoac|instead|cancel|stop|not|no|i mean"
                    + "|la gi|nhu the nao|de lam gi|co duoc|duoc ko|duoc chua|duoc chu|co sao|hay khong|hay sao|" + MEAN + ")\\b");

    // Never remove a number, a free-form argument, a negation, or a final question particle.
    private static final String GAP = "(?:[, …]+| *\\.{3} *)";
    private static final Pattern FILLER = Pattern.compile(
            "(?:^|" + GAP + ")(?:(?:ờ|ừm|ờm|ừ|um|umm|uh)" + GAP + "){1,2}(?=\\p{L})");
    private static final Pattern COURTESY = Pattern.compile(
            "^(?:à[, …]+)?(?:(?:làm phiền|lam phien|phiền|phien|nhờ|nho) (?:bạn|ban|cậu|cau)[, …]+)?");
    private static final Pattern ECHO = Pattern.compile("^(.{4,79}?)" + GAP + "\\1$");
    private static final Pattern REPEAT = Pattern.compile(
            "(?<!\\p{L})(mở|mo|vào|vao|bật|bat|tắt|tat|tăng|tang|giảm|giam|chỉnh|chinh"
            + "|pin|mấy|may|bao nhiêu|bao nhieu|đèn pin|den pin|âm lượng|am luong|độ sáng|do sang)"
            + GAP + "\\1(?!\\p{L})");
    private static final Pattern REPEATED_LABEL = Pattern.compile(
            "^((?:mở|mo|vào|vao) )([\\p{L}]+(?: [\\p{L}]+){0,3})" + GAP + "\\2(?= |$)");
    private static final CommandSequence STOP = new CommandSequence(Collections.emptyList(), true, 0);

    static boolean unsafeLaunch(String text) {
        String raw = CommandParser.command(text);
        String label = AppCommands.label(raw);
        return CommandSession.Confirmation.questionForm(text) || label.endsWith(" à") || label.endsWith(" hả")
                || DOUBT.matcher(CommandParser.foldAccents(label)).find()
                || REPEAT.matcher(raw).find() || FILLER.matcher(raw).find() || ECHO.matcher(raw).matches()
                || repeatedLabel(raw);
    }

    private static boolean repeatedLabel(String raw) {
        var echo = REPEATED_LABEL.matcher(raw);
        return echo.find() && !AppNames.alias(echo.group(2)).isEmpty();
    }

    private static String repair(String raw) {
        String clean = FILLER.matcher(raw).replaceAll(" ").trim();
        clean = COURTESY.matcher(clean).replaceFirst("");
        clean = ECHO.matcher(clean).replaceFirst("$1");
        clean = REPEAT.matcher(clean).replaceAll("$1");
        if (clean.endsWith(" ạ")) clean = clean.substring(0, clean.length() - 2);
        return repeatedLabel(clean) ? REPEATED_LABEL.matcher(clean).replaceFirst("$1$2") : clean;
    }

    private static CommandSequence.Step step(String request) {
        String folded = CommandParser.foldAccents(request);
        String question = SpokenQuestions.match(folded);
        if (question != null) {
            var topic = ShortDialogue.topicOf(question);
            return topic == null ? null : new CommandSequence.Step(topic.query, topic, null, null);
        }
        if (DOUBT.matcher(folded).find() || folded.endsWith(" ha") || folded.endsWith(" a")
                || UNCERTAIN.matcher(request).find()) return null;
        var verb = VERB.matcher(folded);
        if (!verb.lookingAt()) return null;
        // Keep the original accents. “Mộ” and “tặng” do not mean “mở” and “tăng”.
        switch (request.substring(verb.start(1), verb.end(1))) {
            case "mở", "mo", "vào", "vao", "open" -> {
                var label = OPEN_LABEL.matcher(folded.substring(verb.end()));
                if (label.matches()) {
                    String app = AppNames.alias(label.group(1));
                    if (!AppNames.official(app).isEmpty())
                        return new CommandSequence.Step("open " + app, null, null, app);
                }
            }
            case "bật", "bat", "tắt", "tat", "tăng", "tang", "giảm", "giam",
                    "hạ", "ha", "vặn", "van", "chỉnh", "chinh" -> {}
            default -> { return null; }
        }
        String action = SpokenActions.match(request, false);
        if (action == null) return null;
        var change = DeviceInput.parse(action);
        if (!DeviceCommands.localOnly(change) || change.kind() == DeviceInput.Kind.BATTERY
                || change.kind() == DeviceInput.Kind.VOLUME_READ) return null;
        return new CommandSequence.Step(action, null, change, null);
    }

    // Do not infer a new intent from an unrelated, incomplete or ambiguous suffix.
    private static boolean sameSubject(CommandSequence.Step first, CommandSequence.Step last) {
        if (first.app() != null) return last.app() != null;
        if (first.topic() != null) return last.topic() != null;
        if (last.change() == null) return false;
        var kind = last.change().kind();
        return switch (first.change().kind()) {
            case TORCH_ON, TORCH_OFF -> kind == DeviceInput.Kind.TORCH_ON || kind == DeviceInput.Kind.TORCH_OFF;
            case VOLUME_UP, VOLUME_DOWN, VOLUME_SET -> kind == DeviceInput.Kind.VOLUME_UP
                    || kind == DeviceInput.Kind.VOLUME_DOWN || kind == DeviceInput.Kind.VOLUME_SET;
            case BRIGHTNESS_UP, BRIGHTNESS_DOWN, BRIGHTNESS_SET -> kind == DeviceInput.Kind.BRIGHTNESS_UP
                    || kind == DeviceInput.Kind.BRIGHTNESS_DOWN || kind == DeviceInput.Kind.BRIGHTNESS_SET;
            default -> false;
        };
    }

    static CommandSequence parse(String text) {
        if (text == null || text.length() > CommandSession.MAX_REQUEST) return null;
        String raw = CommandParser.command(text);
        String folded = CommandParser.foldAccents(raw);
        if (folded.length() != raw.length()) return null;
        var edit = EDIT.matcher(folded);
        boolean correcting = edit.find();
        // “Ý mình là” may be part of a video title. Leave explicit searches with their own handler.
        if (correcting && edit.group(1) != null && YouTubeSearch.recognizes(text)) return null;
        if (raw.length() > 160) return correcting && AppCommands.opensApp(raw) ? STOP : null;
        String before = correcting ? raw.substring(0, edit.start()) : raw;
        String clean = repair(before);
        if (!correcting && clean.equals(raw)) return null;
        var target = step(clean);
        if (target == null) return correcting && AppCommands.opensApp(before) ? STOP : null;
        if (SensitiveData.privateQuery(text)) return STOP;
        if (correcting) {
            var replacement = step(repair(raw.substring(edit.end())));
            if (replacement == null || !sameSubject(target, replacement)) return STOP;
            target = replacement;
        }
        if (target.needsConfirmation() && CommandSession.Confirmation.questionForm(text)) return STOP;
        // Reuse the sequence's target pinning, lock checks, timeout and one-use approval.
        return new CommandSequence(Collections.singletonList(target), false, 0);
    }
}

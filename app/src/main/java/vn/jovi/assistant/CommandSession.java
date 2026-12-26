package vn.jovi.assistant;

import android.content.Context;
import android.os.SystemClock;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** One command at a time. An answer is consumed exactly once, even when invalid. */
final class CommandSession {
    private static final Pattern COMPOUND = Pattern.compile(
            "[,;]|\\b(?:roi|va|sau do|tiep theo|then|and|search|tim|phat)\\b");
    private static final Pattern REQUEST_PREFIX = Pattern.compile(
            "^(?:hãy|vui lòng|làm ơn|giúp (?:tôi|mình)|hay|vui long|lam on|giup (?:toi|minh)|please)[, ]+",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NEGATED = Pattern.compile(
            "^(?:đừng|chớ|không được|khỏi|do not|don['’]t|never|cancel|hủy|huỷ|huy)(?:[ ,.!?:]|$)"
                    + "|^(?:khong|không|dung) (?:xac nhan|goi|nhan|mo|bam|gui|bat|tat|dat|doc|lam|tim|tra loi|chan|nghe|chay|thuc hien)\\b");
    private static final Pattern REMINDER = Pattern.compile("^(?:nhac (?:toi|minh|hen)|tao loi nhac|dat loi nhac|remind me)\\b");
    private final Communication conversation = new Communication();
    private final Confirmation confirmation = new Confirmation();
    private boolean needsQuery;
    private final CommandLookup appLookup = new CommandLookup();
    private boolean ringing;
    private long queryDeadline;
    private ClockInput.Missing clockField;
    private Runnable dismissInvalid;

    void onInvalidated(Runnable dismiss) { dismissInvalid = dismiss; }

    private void invalidateCall() {
        if (!ringing) return;
        ringing = false;
        confirmation.clear();
        if (dismissInvalid != null) dismissInvalid.run();
    }

    interface Action {
        void run(String command);
    }

    static final class Confirmation {
        private Action action;
        private String command;
        private long deadline;

        void request(String original, long now, Action next) {
            action = next;
            command = original;
            deadline = now + 45_000;
        }

        void clear() {
            action = null;
            command = null;
        }

        boolean pending() { return action != null; }

        boolean consume(String answer, long now) {
            String original = command;
            Action next = action;
            clear();
            if (next == null || now < deadline - 45_000 || now >= deadline || !accepts(answer)) return false;
            next.run(original);
            return true;
        }

        static boolean accepts(String answer) {
            return switch (CommandParser.command(answer)) {
                case "xác nhận", "xac nhan", "đồng ý", "dong y", "đúng rồi", "thực hiện",
                        "confirm", "yes", "do it" -> true;
                default -> false;
            };
        }
    }

    static boolean simpleLaunch(String phrase) {
        return AppCommands.opensApp(phrase) && !DeviceCommands.handles(phrase)
                && YouTubeControls.resultNumber(CommandParser.command(phrase)) == 0
                && !YouTubeSearch.recognizes(phrase)
                && !COMPOUND.matcher(CommandParser.foldAccents(CommandParser.command(phrase))).find();
    }

    void clear() {
        if (ringing) CallCommands.cancelRinging();
        ringing = false;
        appLookup.cancel();
        conversation.clear();
        confirmation.clear();
        clockField = null;
        needsQuery = false;
    }

    boolean confirming() { return confirmation.pending(); }

    boolean waiting() { return confirmation.pending() || needsQuery || clockField != null || conversation.hasPending()
            || appLookup.active() || conversation.lookingUp(); }

    long promptTimeout() { return ringing ? CallCommands.RING_TIMEOUT : 45_000L; }

    // Strip a courtesy prefix only in a new request. Never rewrite a dictated reply.
    static String request(String text) {
        return REQUEST_PREFIX.matcher(CommandParser.stripWakeWord(text)).replaceFirst("");
    }

    static boolean negated(String command) {
        String folded = CommandParser.foldAccents(command);
        if (folded.startsWith("dung ") && (command.startsWith("dừng ") || command.startsWith("dùng "))) return false;
        return NEGATED.matcher(command).find() || NEGATED.matcher(folded).find();
    }

    static boolean orphanConfirmation(String command) {
        return Confirmation.accepts(command) || MessageDraft.confirmsSend(command)
                || MessageDraft.confirmsDraft(command) || Communication.confirms(false, command);
    }

    static boolean media(String text) {
        String command = CommandParser.command(text);
        return YouTubeSearch.recognizes(text) || YouTubeControls.resultNumber(command) > 0 || switch (command) {
            case "pause", "pause video", "tạm dừng", "dừng video", "resume", "resume playback",
                    "phát tiếp", "tiếp tục phát", "next video", "swipe up", "video tiếp theo",
                    "lướt lên", "lướt sang video tiếp theo", "lướt qua video tiếp theo", "lướt lên video tiếp theo" -> true;
            default -> false;
        };
    }

    void receive(Context context, String text, Consumer<String> ask, Consumer<String> feedback,
                 Consumer<String> question, Action execute) {
        if (!WakeService.canHearCommand(context)) {
            clear();
            feedback.accept(context.getString(R.string.wake_unlock));
            return;
        }
        appLookup.cancel();
        if (conversation.lookingUp()) conversation.clear();
        long now = SystemClock.elapsedRealtime();
        String command = CommandParser.command(text);
        if (command.isEmpty() || CommandParser.isCancel(command)) {
            clear();
            feedback.accept(context.getString(R.string.command_cancelled));
            return;
        }
        if (confirmation.pending()) {
            if (!confirmation.consume(text, now)) {
                clear();
                feedback.accept(context.getString(R.string.command_cancelled));
            }
            return;
        }
        if (conversation.hasPending()) {
            conversation.run(context, text, ask, feedback);
            return;
        }
        if (negated(CommandParser.command(request(text))) || ((needsQuery || clockField != null) && now >= queryDeadline)) {
            clear();
            feedback.accept(context.getString(R.string.command_cancelled));
            return;
        }
        if (orphanConfirmation(command)) {
            clear();
            feedback.accept(context.getString(R.string.action_none));
            return;
        }
        if (clockField != null) {
            var field = clockField;
            clockField = null;
            text = field.complete(text);
            if (text == null) {
                feedback.accept(context.getString(R.string.clock_invalid));
                return;
            }
        } else if (needsQuery) {
            needsQuery = false;
            text = "tìm video " + CommandParser.stripWakeWord(text) + " trên YouTube";
        } else {
            text = request(text);
        }
        command = CommandParser.command(text);
        if (command.isEmpty() || CommandParser.isCancel(command) || negated(command)) {
            clear();
            feedback.accept(context.getString(R.string.command_cancelled));
            return;
        }
        if (text.length() > 500) {
            feedback.accept(context.getString(R.string.ai_question_too_long));
            return;
        }
        if (ReaderActivity.isStopCommand(command)) {
            ReaderActivity.run(context, text, feedback);
            return;
        }
        if (YouTubeSearch.needsQuery(text)) {
            needsQuery = true;
            queryDeadline = now + 45_000;
            ask.accept(context.getString(R.string.youtube_ask_query));
            return;
        }
        if (simpleLaunch(text)) {
            AppCommands.launchOnly(context, text, feedback, appLookup);
            return;
        }
        CallInput call = CallInput.parse(text);
        if (call != null) {
            if (!CallCommands.prepare(context, text, feedback, this::invalidateCall)) return;
        } else if (conversation.run(context, text, ask, feedback)) {
            return;
        }
        boolean clock = ClockInput.handles(command);
        if (clock && !ClockInput.valid(command)) {
            clockField = ClockInput.missing(command);
            if (clockField != null) {
                queryDeadline = now + 45_000;
                ask.accept(context.getString(clockField == ClockInput.Missing.ALARM
                        ? R.string.ask_alarm_time : R.string.ask_duration));
                return;
            }
            feedback.accept(context.getString(R.string.clock_invalid));
            return;
        }
        if (clock) {
            var alarm = ClockInput.requestedAlarm(text);
            if (alarm != null && alarm.day() == ClockInput.Day.TODAY
                    && !alarm.time().isAfter(java.time.LocalTime.now())) {
                feedback.accept(context.getString(R.string.clock_past));
                return;
            }
        }
        DeviceInput device = DeviceInput.parse(text);
        if (device != null && switch (device.kind()) {
            case BATTERY, VOLUME_READ, INVALID_VOLUME -> true;
            default -> false;
        }) {
            DeviceCommands.run(context, text, feedback);
            return;
        }
        ScreenInput screen = ScreenInput.parse(text);
        if (screen != null && ((screen.action() == ScreenInput.Action.CLICK && ScreenSafety.restrictedClick(screen.payload()))
                || (screen.action() == ScreenInput.Action.TYPE && ScreenSafety.sensitiveText(screen.payload())))) {
            feedback.accept(context.getString(R.string.action_screen_protected));
            return;
        }
        if (REMINDER.matcher(CommandParser.foldAccents(command)).find()) {
            feedback.accept(context.getString(R.string.action_reminder));
            return;
        }
        if (call == null && device == null && screen == null && !clock && !ReaderActivity.handles(command)) {
            boolean media = media(text);
            if (media && YouTubeSearch.unsafe(text)) {
                feedback.accept(context.getString(R.string.action_private_query));
                return;
            }
            if (media && YouTubeSearch.malformedSequence(text)) {
                feedback.accept(context.getString(R.string.action_youtube_unknown));
                return;
            }
            if (media && YouTubeSearch.searchAndPlay(text) != null) {
                if (!AppPolicy.canLaunch(context, YouTubeSearch.PACKAGE)) {
                    feedback.accept(context.getString(R.string.action_youtube_unavailable));
                    return;
                }
                if (!TikTokService.readyForSearch(context)) {
                    feedback.accept(context.getString(R.string.action_youtube_help));
                    return;
                }
            }
            if (context instanceof MainActivity && media && !YouTubeSearch.recognizes(text)) {
                feedback.accept(context.getString(R.string.screen_help));
                return;
            }
            if (!media && !HealthCommands.handles(text)) {
                QuestionRoute route = QuestionRoute.classify(text);
                if (route == QuestionRoute.PRIVATE) feedback.accept(context.getString(R.string.local_not_sent));
                else if (route != QuestionRoute.NONE) question.accept(text);
                else feedback.accept(context.getString(R.string.action_unknown));
                return;
            }
        }
        if (screen != null && context instanceof MainActivity) {
            feedback.accept(context.getString(R.string.screen_help));
            return;
        }
        ringing = call != null && call.incoming();
        ZoneId zone = clock ? ZoneId.systemDefault() : null;
        LocalDate date = clock ? LocalDate.now(zone) : null;
        confirmation.request(text, now, confirmed -> {
            if (!WakeService.canHearCommand(context)) {
                clear();
                feedback.accept(context.getString(R.string.wake_unlock));
            } else if (clock && (!zone.equals(ZoneId.systemDefault()) || !date.equals(LocalDate.now(zone)))) {
                feedback.accept(context.getString(R.string.action_invalid_day));
            } else if (call != null) {
                ringing = false;
                CallCommands.run(context, confirmed, feedback);
            } else if (device != null) {
                DeviceCommands.run(context, confirmed, feedback);
            } else {
                execute.run(confirmed);
            }
        });
        String summary = clock ? ClockCommands.confirmation(context, text) : text;
        if (device != null && device.kind() == DeviceInput.Kind.WIFI_SETTINGS) summary = context.getString(R.string.confirm_wifi);
        if (device != null && device.kind() == DeviceInput.Kind.BLUETOOTH_SETTINGS) summary = context.getString(R.string.confirm_bluetooth);
        ask.accept(context.getString(R.string.action_confirm, summary));
    }
}

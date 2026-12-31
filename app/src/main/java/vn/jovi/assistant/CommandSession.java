package vn.jovi.assistant;

import android.content.Context;
import android.os.SystemClock;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** One command at a time. An answer is consumed exactly once, even when invalid. */
final class CommandSession {
    static final int MAX_REQUEST = 500;
    private static final Pattern COMPOUND = Pattern.compile(
            "[,;]|\\b(?:roi|va|sau do|tiep theo|then|and|search|tim|phat)\\b");
    private static final Pattern REQUEST_PREFIX = Pattern.compile(
            "^(?:hãy|vui lòng|làm ơn|giúp (?:tôi|mình)|hay|vui long|lam on|giup (?:toi|minh)|please)[, ]+",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern NEGATED = Pattern.compile(
            "^(?:đừng|chớ|không được|khỏi|khoan|hổng|hông|do not|don['’]t|never|cancel|hủy|huỷ|huy)(?:[ ,.!?:]|$)"
                    + "|^(?:khong|không|dung|hong|khoi|thoi) (?:xac nhan|goi|nhan|mo|phat|chon|bam|gui|bat|tat|dat|doc|lam|tim|tra loi|chan|nghe|chay|thuc hien|ghi|them|tao|phan tich|vao|xem|tu dong hoa)\\b");
    private final ShortDialogue dialogue = new ShortDialogue();
    private final LocalCommandAnswer localAnswers = new LocalCommandAnswer();
    private final WeatherContext weather = new WeatherContext();
    private final Communication conversation = new Communication();
    private final Confirmation confirmation = new Confirmation();
    private boolean needsQuery;
    private final CommandLookup appLookup = new CommandLookup();
    private Consumer<String> appChoice;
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
        private boolean videoResult;
        private ReminderCommands.Review reminder;

        void request(String original, long now, Action next) {
            action = next;
            command = original;
            deadline = now + 45_000;
            videoResult = false;
            reminder = null;
        }

        void requestReminder(String text, long now, ReminderCommands.Review review) {
            request(text, now, review::open);
            reminder = review;
        }

        boolean reviseReminder(String answer, long now) {
            return active(now) && reminder != null && reminder.revise(answer);
        }

        boolean editingReminder() { return reminder != null; }

        void requestVideoResult(String original, long now, Action next) {
            request(original, now, next);
            videoResult = true;
        }

        private boolean active(long now) {
            return pending() && now >= deadline - 45_000 && now < deadline;
        }

        // An edit replaces the reviewed ordinal, never the screen, executor or original deadline.
        // The caller must show the new request, then wait for a separate explicit confirmation.
        String reviseVideoResult(String answer, long now) {
            if (!videoResult || !active(now)) return null;
            String revised = YouTubeControls.correctedResult(command, answer);
            if (revised != null) command = revised;
            return revised;
        }

        void clear() {
            action = null;
            command = null;
            videoResult = false;
            reminder = null;
        }

        boolean pending() { return action != null; }

        boolean consume(String answer, long now) {
            String original = command;
            Action next = active(now) ? action : null;
            clear();
            if (next == null || !accepts(answer)) return false;
            next.run(original);
            return true;
        }

        static boolean questionForm(String answer) {
            return answer == null || answer.indexOf('?') >= 0 || answer.indexOf('？') >= 0
                    || answer.indexOf('؟') >= 0 || answer.indexOf('⁇') >= 0
                    || answer.indexOf('⁈') >= 0 || answer.indexOf('⁉') >= 0;
        }

        static boolean accepts(String answer) {
            if (questionForm(answer)) return false;
            return switch (CommandParser.command(answer)) {
                case "xác nhận", "xac nhan", "đồng ý", "dong y", "đúng rồi", "thực hiện",
                        "confirm", "yes", "do it" -> true;
                default -> false;
            };
        }
    }

    static boolean simpleLaunch(String phrase) {
        return AppCommands.opensApp(phrase) && !SpokenRevision.unsafeLaunch(phrase) && !DeviceCommands.handles(phrase)
                && !YouTubeControls.looksLikeResult(CommandParser.command(phrase))
                && !YouTubeSearch.recognizes(phrase)
                && !COMPOUND.matcher(CommandParser.foldAccents(CommandParser.command(phrase))).find();
    }

    void clear() {
        localAnswers.clear();
        weather.clear();
        dialogue.clear();
        startTurn();
    }

    // Reset one-shot actions while preserving short-lived read-only topics.
    void startTurn() {
        appChoice = null;
        if (ringing) CallCommands.cancelRinging();
        ringing = false;
        appLookup.cancel();
        conversation.clear();
        confirmation.clear();
        clockField = null;
        needsQuery = false;
    }

    boolean editingReminder() { return confirmation.editingReminder(); }

    boolean confirming() { return confirmation.pending(); }

    boolean waiting() { return appChoice != null || confirmation.pending() || needsQuery || clockField != null || conversation.hasPending()
            || appLookup.active() || conversation.lookingUp(); }

    long promptTimeout() {
        if (ringing) return CallCommands.RING_TIMEOUT;
        if (confirmation.pending()) return Math.max(0L, confirmation.deadline - SystemClock.elapsedRealtime());
        return 45_000L;
    }

    boolean hasPanelTopic(long now) {
        return !waiting() && dialogue.active(now);
    }

    // No confirmation, dictation, web search, app or screen operations can enter this path.
    private ShortDialogue.Topic panelTopic(ShortDialogue state, String text, long now) {
        if (waiting() || text == null || text.length() > MAX_REQUEST || SensitiveData.privateQuery(text)) return null;
        var phrase = request(text);
        var command = CommandParser.command(phrase);
        if (command.isEmpty() || CommandParser.isCancel(command) || negated(command)
                || orphanConfirmation(command)) return null;
        return ShortDialogue.topicOf(state.resolve(NaturalPhrases.rewrite(phrase), now));
    }

    String resolvePanelTopic(String text, long now) {
        var topic = panelTopic(dialogue.copy(), text, now);
        return topic == null ? null : topic.query;
    }

    boolean receivePanelTopic(Context context, String text, Consumer<String> feedback) {
        long now = SystemClock.elapsedRealtime();
        if (!hasPanelTopic(now) || !WakeService.canHearCommand(context)) return false;
        return answerPanelTopic(context, panelTopic(dialogue, text, now), feedback);
    }

    // Only fixed local shortcuts selected by touch. Never run a general command.
    boolean receiveIslandTopic(Context context, String text, Consumer<String> feedback) {
        if (waiting() || !WakeService.canHearCommand(context)) return false;
        clear();
        return answerPanelTopic(context, panelTopic(dialogue, text, SystemClock.elapsedRealtime()), feedback);
    }

    boolean receiveWakeTopic(Context context, String text, Consumer<String> feedback) {
        if (waiting() || !WakeQuery.allowed(text) || !WakeQuery.enabled(context)) return false;
        clear();
        return answerPanelTopic(context, panelTopic(dialogue, text, SystemClock.elapsedRealtime()), feedback);
    }

    private boolean answerPanelTopic(Context context, ShortDialogue.Topic topic, Consumer<String> feedback) {
        if (topic == null) {
            clear();
            return false;
        }
        var result = readTopic(context, topic);
        if (!result.success()) clear();
        feedback.accept(result.message());
        return true;
    }

    private static DeviceCommands.Result readTopic(Context context, ShortDialogue.Topic topic) {
        if (!WakeService.canHearCommand(context)) return DeviceCommands.Result.failed(context, R.string.wake_unlock);
        return switch (topic) {
            case TIME -> new DeviceCommands.Result(true, GeminiQuestion.localCalendar(context, QuestionRoute.TIME));
            case DATE -> new DeviceCommands.Result(true, GeminiQuestion.localCalendar(context, QuestionRoute.DATE));
            case BATTERY -> DeviceCommands.local(context, new DeviceInput(DeviceInput.Kind.BATTERY, -1));
            case VOLUME -> DeviceCommands.local(context, new DeviceInput(DeviceInput.Kind.VOLUME_READ, -1));
        };
    }

    // Strip a courtesy prefix only in a new request. Never rewrite a dictated reply.
    static String request(String text) {
        String fresh = CommandParser.stripWakeWord(text);
        if (text != null && !fresh.equals(text.trim()) && text.trim().matches("(?iu)^(?:jovi|giô vi|giôvi|joby)[, ].*")) {
            fresh = fresh.replaceFirst("(?iu)^(?:ơi|oi)[, ]+", "");
        }
        return REQUEST_PREFIX.matcher(fresh).replaceFirst("");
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

    static int choiceIndex(String answer) {
        return switch (CommandParser.foldAccents(CommandParser.command(answer)).replaceFirst("^(?:so|number|option|chon|choose) ", "")) {
            case "1", "mot", "one", "first" -> 0;
            case "2", "hai", "two", "second" -> 1;
            case "3", "ba", "three", "third" -> 2;
            case "4", "bon", "four", "fourth" -> 3;
            case "5", "nam", "five", "fifth" -> 4;
            default -> -1;
        };
    }

    void reviewApps(Context context, java.util.Map<String, android.content.pm.ResolveInfo> matches,
                    Consumer<String> ask, Consumer<String> feedback) {
        if (matches.size() > 5) {
            feedback.accept(context.getString(R.string.app_more_detail));
            return;
        }
        var ids = new java.util.ArrayList<>(matches.keySet());
        var labels = new java.util.ArrayList<String>();
        for (String id : ids) {
            String name = WebSummary.clean(matches.get(id).loadLabel(context.getPackageManager()).toString());
            labels.add(name.substring(0, Math.min(60,name.length())) + " (" + id + ")");
        }
        Consumer<Integer> review = index -> {
            String id = ids.get(index);
            confirmation.request(id, SystemClock.elapsedRealtime(), chosen ->
                    AppCommands.openResolved(context, java.util.Collections.singletonMap(chosen,matches.get(chosen)), feedback));
            ask.accept(context.getString(R.string.app_review_open, labels.get(index)));
        };
        if (ids.size()==1) {
            review.accept(0);
            return;
        }
        StringBuilder prompt = new StringBuilder(context.getString(R.string.app_choose_match));
        for (int i=0; i<labels.size(); i++) prompt.append("\n").append(i+1).append(". ").append(labels.get(i));
        queryDeadline = SystemClock.elapsedRealtime()+45000;
        appChoice = answer -> {
            int index = choiceIndex(answer);
            if (index<0 || index>=ids.size()) feedback.accept(context.getString(R.string.command_cancelled));
            else review.accept(index);
        };
        ask.accept(prompt.toString());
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
        if (appChoice != null) {
            var reply = appChoice;
            appChoice = null;
            if (now >= queryDeadline) feedback.accept(context.getString(R.string.command_cancelled));
            else reply.accept(command);
            return;
        }
        if (confirmation.pending()) {
            if (confirmation.reviseReminder(text, now)) return;
            String revised = confirmation.reviseVideoResult(text, now);
            if (revised != null) {
                ask.accept(context.getString(R.string.action_confirm, revised));
            } else if (!confirmation.consume(text, now)) {
                clear();
                feedback.accept(context.getString(R.string.command_cancelled));
            }
            return;
        }
        if (conversation.hasPending()) {
            conversation.run(context, text, ask, feedback);
            return;
        }
        if (!needsQuery && clockField == null) {
            text = WakeAlias.strip(context, text);
            command = CommandParser.command(text);
            if (command.isEmpty() || CommandParser.isCancel(command)) {
                clear();
                feedback.accept(context.getString(R.string.command_cancelled));
                return;
            }
        }
        if (negated(CommandParser.command(request(text))) || ((needsQuery || clockField != null) && now >= queryDeadline)) {
            clear();
            feedback.accept(context.getString(R.string.command_cancelled));
            return;
        }
        if ((clockField != null || needsQuery) && orphanConfirmation(command)) {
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
            if (SensitiveData.privateQuery(text)) {
                clear();
                feedback.accept(context.getString(R.string.action_private_query));
                return;
            }
            text = YouTubeSearch.completeQuery(text);
            if (text == null) {
                clear();
                feedback.accept(context.getString(R.string.intelligence_clarify));
                return;
            }
        } else {
            if (text.length() > MAX_REQUEST) {
                clear();
                feedback.accept(context.getString(R.string.ai_question_too_long));
                return;
            }
            text = request(text);
            command = CommandParser.command(text);
            if (command.isEmpty() || CommandParser.isCancel(command)) {
                clear();
                feedback.accept(context.getString(R.string.command_cancelled));
                return;
            }
            if (orphanConfirmation(command)) {
                clear();
                feedback.accept(context.getString(R.string.action_none));
                return;
            }
            if (QuestionRoute.greetsAssistant(text, AssistantProfile.name(context))) {
                clear();
                feedback.accept(AssistantProfile.intro(context));
                return;
            }
            boolean vi = context.getResources().getConfiguration().getLocales().get(0).getLanguage().equals("vi");
            String answer = localAnswers.resolve(text, vi, now);
            if (answer != null) {
                dialogue.clear();
                weather.clear();
                feedback.accept(answer);
                return;
            }
            var hint = NaturalPhrases.suggestion(text);
            if (hint != null) {
                clear();
                feedback.accept(hint.reply(context));
                return;
            }
            var preference = PersonalMemory.parse(text);
            if (preference != null) {
                clear();
                text = PersonalMemory.handle(context, preference, confirmation, now, ask, feedback);
                if (text == null) return;
                command = CommandParser.command(text);
            }
            String recall = Recall.query(text);
            if (recall != null) {
                clear();
                if (context instanceof MainActivity main) main.recall(recall);
                else feedback.accept(context.getString(R.string.memory_chat));
                return;
            }
            var workspace = WorkspaceRequest.parse(text);
            if (workspace != null || AutomationActivity.handles(text)) {
                clear();
                if (!WakeService.canHearCommand(context)) {
                    feedback.accept(context.getString(R.string.wake_unlock));
                    return;
                }
                try {
                    if (workspace == null) {
                        feedback.accept(context.getString(AutomationActivity.open(context, text)));
                        return;
                    }
                    switch (workspace.target()) {
                        case PLANNER -> PlannerActivity.open(context, workspace.draft());
                        case STUDY -> context.startActivity(new android.content.Intent(context, StudyActivity.class)
                                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
                        default -> {
                            ConversationActivity.open(context, workspace.target().name());
                            feedback.accept(context.getString(R.string.summary_opened));
                            return;
                        }
                    }
                    feedback.accept(context.getString(R.string.intelligence_review));
                } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
                    feedback.accept(context.getString(R.string.intelligence_unavailable));
                }
                return;
            }
            var sequence = SpokenRevision.parse(text);
            if (sequence == null) sequence = CommandSequence.parse(text);
            if (sequence != null) {
                clear();
                sequence.runOnDevice(context, confirmation, step -> {
                    if (step.topic() == null) {
                        dialogue.clear();
                        return DeviceCommands.local(context, step.change());
                    }
                    var result = readTopic(context, step.topic());
                    if (result.success()) dialogue.resolve(step.topic().query, SystemClock.elapsedRealtime());
                    return result;
                }, ask, feedback);
                return;
            }
            text = dialogue.resolve(NaturalPhrases.rewrite(text), now);
            if (text == null) {
                clear();
                feedback.accept(context.getString(R.string.intelligence_clarify));
                return;
            }
            if (QuestionSettings.onlineEnabled(context)) text = weather.resolve(text, now);
            else weather.clear();
            if (RoutineCommands.handles(text)) {
                feedback.accept(context.getString(RoutineCommands.open(context)));
                return;
            }
            if (ReminderCommands.handles(text)) {
                ReminderCommands.prepare(context, text, ask, feedback, confirmation);
                return;
            }
        }
        command = CommandParser.command(text);
        if (command.isEmpty() || CommandParser.isCancel(command) || negated(command)) {
            clear();
            feedback.accept(context.getString(R.string.command_cancelled));
            return;
        }
        if (text.length() > MAX_REQUEST) {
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
            AppCommands.launchOnly(context, text, feedback, appLookup, this, ask);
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
            case BATTERY, VOLUME_READ, INVALID_VOLUME, INVALID_BRIGHTNESS, INVALID_DESTINATION -> true;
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
        boolean videoResult = false;
        if (call == null && device == null && screen == null && !clock && !ReaderActivity.handles(command)) {
            boolean media = media(text);
            if (!media && YouTubeControls.looksLikeResult(command)) {
                feedback.accept(context.getString(R.string.action_youtube_unknown));
                return;
            }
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
            videoResult = YouTubeControls.resultNumber(command) > 0;
            if (videoResult && !TikTokService.readyForSearch(context)) {
                feedback.accept(context.getString(R.string.action_youtube_help));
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
        var shown = clock ? java.time.ZonedDateTime.now() : null;
        var chosenAlarm = clock ? ClockInput.requestedAlarm(text) : null;
        Action dispatch = confirmed -> {
            if (!WakeService.canHearCommand(context)) {
                clear();
                feedback.accept(context.getString(R.string.wake_unlock));
            } else if (clock && (!shown.getZone().equals(ZoneId.systemDefault()) || !shown.toLocalDate().equals(LocalDate.now(shown.getZone())))) {
                feedback.accept(context.getString(R.string.action_invalid_day));
            } else if (chosenAlarm != null && !chosenAlarm.sameRequest(shown, java.time.ZonedDateTime.now())) {
                feedback.accept(context.getString(R.string.clock_check_date));
            } else if (call != null) {
                ringing = false;
                CallCommands.run(context, confirmed, feedback);
            } else if (device != null) {
                DeviceCommands.run(context, confirmed, feedback);
            } else {
                execute.run(confirmed);
            }
        };
        if (videoResult) confirmation.requestVideoResult(text, now, dispatch);
        else confirmation.request(text, now, dispatch);
        String summary = clock ? ClockCommands.confirmation(context, text, shown) : text;
        if (device != null && device.kind() == DeviceInput.Kind.DIRECTIONS) {
            summary = context.getString(R.string.directions_confirm, text);
        }
        if (device != null && device.kind() == DeviceInput.Kind.WIFI_SETTINGS) summary = context.getString(R.string.confirm_wifi);
        if (device != null && device.kind() == DeviceInput.Kind.BLUETOOTH_SETTINGS) summary = context.getString(R.string.confirm_bluetooth);
        ask.accept(context.getString(R.string.action_confirm, summary));
    }
}

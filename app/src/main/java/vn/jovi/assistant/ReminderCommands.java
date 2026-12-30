package vn.jovi.assistant;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.provider.CalendarContract;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** Review a single reminder. Only the chosen editor's Save button may commit it. */
final class ReminderCommands {
    private ReminderCommands() {}

    // Keep the original accents and capitalization in event titles. “Nhạc” is music.
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern PREFIX = Pattern.compile(
            "^(?:(?:nh(?:ắ|a)c (?:(?:cho|giúp|giup|giùm|gium) )?(?:tôi|toi|mình|minh|tao|tớ|to|tui|anh|chị|chi|em|hẹn|hen)|nhắc)"
                    + "|(?:tạo|tao|đặt|dat) (?:lời|loi) (?:nhắc|nhac)|remind me(?: to)?)"
                    + "(?: +|$)", FLAGS);
    private static final Pattern WHEN = Pattern.compile(" +(?:lúc|luc|at) +", FLAGS);
    private static final Pattern END = Pattern.compile("[.,!]* *(?: (?:nhé|nhe|nha|please))?[.,!]*$", FLAGS);
    private static final Pattern LOCAL = Pattern.compile(" (?:trong (?:Jovi|sổ tay|so tay)|in Jovi)$", FLAGS);
    private static final Pattern EXTRA_DATE = Pattern.compile(
            "(?:^| )(?:hôm nay|hom nay|ngày mai|ngay mai|mai|tomorrow|today|sáng mai|tối mai|chiều mai)$", FLAGS);
    private static final Pattern CONTROL = Pattern.compile("[\\p{Cf}\\p{Cc}]");
    private static final Pattern CHANGE = Pattern.compile(
            "(?:(?:a(?: khong)?|nham roi|xin loi|sorry|wait)[, ]+)?"
                    + "(?:(?:doi|sua|chuyen)(?: lai)?(?: gio)?(?: (?:loi nhac|lich nhac)(?: vua roi| vua luu)?)?"
                    + " (?:thanh|sang|qua|luc)|(?:change|move|reschedule)(?: it| (?:the |my )?reminder)? to)"
                    + " (?:luc |at )?(.+)");
    private static final Pattern TIME_MARK = Pattern.compile(
            "\\b(?:gio|sang|trua|chieu|toi|dem|[0-9]{1,2}(?:h[0-9]{0,2}|:[0-9]{2}|[ap]m)|[ap]\\.?m)\\b");
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy", Locale.ROOT);

    record Draft(String title, ZonedDateTime start) {}

    static boolean handles(String text) {
        return PREFIX.matcher(CommandParser.stripWakeWord(text)).find() || changeTime(text, false) != null;
    }

    private static boolean unsafe(String text) {
        return text == null || text.length() > CommandSession.MAX_REQUEST || CONTROL.matcher(text).find()
                || CommandSession.Confirmation.questionForm(text) || SensitiveData.privateQuery(text);
    }

    private static String clean(String text) {
        return END.matcher(CommandParser.stripWakeWord(text)).replaceFirst("").trim();
    }

    static Draft parse(String text, ZonedDateTime now) {
        if (unsafe(text)) return null;
        String clean = LOCAL.matcher(clean(text)).replaceFirst("");
        var prefix = PREFIX.matcher(clean);
        if (!prefix.find()) return null;
        String body = clean.substring(prefix.end());
        var separator = WHEN.matcher(body);
        if (!separator.find()) return null;
        String title = body.substring(0, separator.start()).trim();
        String when = body.substring(separator.end()).trim();
        if (title.isEmpty() || title.length() > 120 || EXTRA_DATE.matcher(title).find()
                || !Pattern.compile("[\\p{L}\\p{N}]").matcher(title).find()) return null;
        return at(title, when, now, null);
    }

    private static Draft at(String title, String when, ZonedDateTime now, ZonedDateTime previous) {
        var alarm = ClockInput.requestedAlarm("đặt báo thức " + when);
        if (alarm == null) return null;
        // A time-only correction keeps the reviewed date, even when tomorrow is a new year.
        var day = previous != null && alarm.day() == ClockInput.Day.NEXT
                ? previous.toLocalDate() : alarm.date(now);
        var local = day.atTime(alarm.time());
        if (now.getZone().getRules().getValidOffsets(local).size() != 1) return null;
        ZonedDateTime start = local.atZone(now.getZone());
        return start.isAfter(now) ? new Draft(title, start) : null;
    }

    private static String changeTime(String text, boolean pending) {
        if (text == null || text.length() > CommandSession.MAX_REQUEST) return null;
        String raw = clean(text).toLowerCase(Locale.ROOT);
        String folded = CommandParser.foldAccents(raw);
        if (folded.length() != raw.length()) return null;
        var change = CHANGE.matcher(folded);
        int start;
        if (change.matches()) start = change.start(1);
        else if (pending) start = 0;
        else return null;
        // “sang” in “đổi sang” introduces the change and does not mean “sáng” (morning).
        if (!TIME_MARK.matcher(folded.substring(start)).find()) return null;
        // Preserve the accents so ClockInput can distinguish “bây giờ” from “bảy giờ”.
        return raw.substring(start);
    }

    static Draft corrected(Draft previous, String text, ZonedDateTime now, boolean pending) {
        if (previous == null || unsafe(text) || !previous.start().getZone().equals(now.getZone())
                || !previous.start().isAfter(now)) return null;
        String when = changeTime(text, pending);
        return when == null ? null : at(previous.title(), when, now, previous.start());
    }

    // Held only by the original one-shot Confirmation. Editing never renews its deadline.
    static final class Review {
        private final Supplier<ZonedDateTime> clock;
        private final ZonedDateTime shown;
        private final Consumer<Draft> display, submit;
        private Draft draft;

        Review(Draft draft, ZonedDateTime shown, Supplier<ZonedDateTime> clock,
               Consumer<Draft> display, Consumer<Draft> submit) {
            this.draft = draft;
            this.shown = shown;
            this.clock = clock;
            this.display = display;
            this.submit = submit;
        }

        private boolean current(ZonedDateTime now) {
            return shown.getZone().equals(now.getZone()) && shown.toLocalDate().equals(now.toLocalDate())
                    && draft.start().isAfter(now);
        }

        boolean revise(String answer) {
            ZonedDateTime now = clock.get();
            if (!current(now)) return false;
            Draft changed = corrected(draft, answer, now, true);
            if (changed == null) return false;
            draft = changed;
            display.accept(changed);
            return true;
        }

        void open(String original) {
            submit.accept(current(clock.get()) ? draft : null);
        }
    }

    private static Intent editor() {
        return new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI);
    }

    private static ComponentName target(Context context) {
        try {
            ComponentName app = editor().resolveActivity(context.getPackageManager());
            if (app != null && AppPolicy.canInteract(context, app.getPackageName())) return app;
        } catch (SecurityException ignored) {
            // No handoff if Android denies package access.
        }
        return null;
    }

    static void prepare(Context context, String text, Consumer<String> ask,
                        Consumer<String> feedback, CommandSession.Confirmation confirmation) {
        ZonedDateTime now = ZonedDateTime.now();
        long elapsed = SystemClock.elapsedRealtime();
        boolean correction = changeTime(text, false) != null;
        // Consume the last local reference even on a malformed or unrelated new reminder.
        var recent = PlannerReminder.takeRecent(now, elapsed);
        var previous = correction ? recent : null;
        if (correction && previous == null) {
            feedback.accept(context.getString(R.string.reminder_no_recent));
            return;
        }
        Draft draft = previous == null ? parse(text, now)
                : corrected(new Draft("", previous.start()), text, now, false);
        if (draft == null) {
            feedback.accept(context.getString(R.string.reminder_format));
            return;
        }
        ComponentName app = previous != null || LOCAL.matcher(clean(text)).find() ? null : target(context);
        Consumer<Draft> display = proposed -> {
            String date = DISPLAY.format(proposed.start());
            if (previous != null) ask.accept(context.getString(R.string.reminder_reschedule,
                    DISPLAY.format(previous.start()), date));
            else if (app == null) ask.accept(context.getString(R.string.reminder_local_review, proposed.title(), date));
            else ask.accept(context.getString(R.string.reminder_review, proposed.title(), date, app.getPackageName()));
        };
        Review review = new Review(draft, now, ZonedDateTime::now, display, confirmed -> {
            if (!WakeService.canHearCommand(context)) {
                feedback.accept(context.getString(R.string.wake_unlock));
            } else if (confirmed == null || (app != null && !app.equals(target(context)))) {
                feedback.accept(context.getString(R.string.command_cancelled));
            } else if (app == null) {
                try {
                    PlannerActivity.openReminder(context, confirmed, previous);
                    feedback.accept(context.getString(R.string.reminder_local_opened));
                } catch (ActivityNotFoundException | SecurityException error) {
                    feedback.accept(context.getString(R.string.intelligence_unavailable));
                }
            } else {
                launch(context, app, confirmed, feedback);
            }
        });
        confirmation.requestReminder(text, elapsed, review);
        display.accept(draft);
    }

    private static void launch(Context context, ComponentName app, Draft draft, Consumer<String> feedback) {
        long start = draft.start().toInstant().toEpochMilli();
        Intent intent = editor().setComponent(app)
                .putExtra(CalendarContract.Events.TITLE, draft.title())
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start + 15 * 60_000L);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            feedback.accept(context.getString(R.string.reminder_editor_opened));
        } catch (ActivityNotFoundException | SecurityException error) {
            feedback.accept(context.getString(R.string.reminder_calendar_missing));
        }
    }
}

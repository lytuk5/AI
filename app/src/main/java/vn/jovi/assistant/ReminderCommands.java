package vn.jovi.assistant;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.CalendarContract;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/** Build a draft only. Calendar owns the reminder settings and the final Save button. */
final class ReminderCommands {
    private ReminderCommands() {}

    // Keep the original accents and capitalization in event titles. "Nhạc" is music.
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final Pattern PREFIX = Pattern.compile(
            "^(?:(?:nh(?:ắ|a)c (?:cho )?(?:tôi|toi|mình|minh|tao|tớ|to|hẹn|hen)|nhắc)"
                    + "|(?:tạo|tao|đặt|dat) (?:lời|loi) (?:nhắc|nhac)|remind me(?: to)?)"
                    + "(?: +|$)", FLAGS);
    private static final Pattern WHEN = Pattern.compile(" +(?:lúc|luc|at) +", FLAGS);
    private static final Pattern END = Pattern.compile("[.,!?]* *(?: (?:nhé|nhe|nha|please))?[.,!?]*$", FLAGS);
    private static final Pattern EXTRA_DATE = Pattern.compile(
            "(?:^| )(?:hôm nay|hom nay|ngày mai|ngay mai|mai|tomorrow|today|sáng mai|tối mai|chiều mai)$", FLAGS);

    record Draft(String title, ZonedDateTime start) {}

    static boolean handles(String text) {
        return PREFIX.matcher(CommandParser.stripWakeWord(text)).find();
    }

    static Draft parse(String text, ZonedDateTime now) {
        if (text == null || text.length() > 500 || text.matches("(?s).*[\\p{Cf}\\p{Cc}].*")
                || SensitiveData.privateQuery(text)) return null;
        String clean = END.matcher(CommandParser.stripWakeWord(text)).replaceFirst("").trim();
        var prefix = PREFIX.matcher(clean);
        if (!prefix.find()) return null;
        String body = clean.substring(prefix.end());
        var separator = WHEN.matcher(body);
        if (!separator.find()) return null;
        String title = body.substring(0, separator.start()).trim();
        String when = body.substring(separator.end()).trim();
        if (title.isEmpty() || title.length() > 120 || EXTRA_DATE.matcher(title).find()
                || !Pattern.compile("[\\p{L}\\p{N}]").matcher(title).find()) return null;
        var alarm = ClockInput.requestedAlarm("đặt báo thức " + when);
        if (alarm == null) return null;
        var local = alarm.date(now).atTime(alarm.time());
        if (now.getZone().getRules().getValidOffsets(local).size() != 1) return null;
        ZonedDateTime start = local.atZone(now.getZone());
        return start.isAfter(now) ? new Draft(title, start) : null;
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
        Draft draft = parse(text, ZonedDateTime.now());
        if (draft == null) {
            feedback.accept(context.getString(R.string.reminder_format));
            return;
        }
        ComponentName app = target(context);
        if (app == null) {
            feedback.accept(context.getString(R.string.reminder_calendar_missing));
            return;
        }
        String date = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy", Locale.ROOT).format(draft.start());
        confirmation.request(text, android.os.SystemClock.elapsedRealtime(), confirmed -> {
            if (!WakeService.canHearCommand(context)) {
                feedback.accept(context.getString(R.string.wake_unlock));
                return;
            }
            if (!draft.equals(parse(confirmed, ZonedDateTime.now())) || !app.equals(target(context))) {
                feedback.accept(context.getString(R.string.command_cancelled));
                return;
            }
            launch(context, app, draft, feedback);
        });
        ask.accept(context.getString(R.string.reminder_review, draft.title(), date, app.getPackageName()));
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


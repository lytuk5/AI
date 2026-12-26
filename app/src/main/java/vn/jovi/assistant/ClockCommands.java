package vn.jovi.assistant;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.AlarmClock;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.function.Consumer;

final class ClockCommands {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT);

    static Intent parse(String command) {
        return parse(command, ClockInput.requestedAlarm(command), ZonedDateTime.now());
    }

    private static Intent parse(String command, ClockInput.Alarm alarm, ZonedDateTime now) {
        if (alarm != null) {
            // Never send an hour-only SET_ALARM if the next occurrence is on the wrong date.
            if (!alarm.canSet(now)) return new Intent(AlarmClock.ACTION_SHOW_ALARMS);
            return new Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, alarm.time().getHour())
                    .putExtra(AlarmClock.EXTRA_MINUTES, alarm.time().getMinute());
        }
        int seconds = ClockInput.timerSeconds(command);
        return seconds < 1 ? null : new Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds);
    }

    static String confirmation(Context context, String phrase) {
        var alarm = ClockInput.requestedAlarm(phrase);
        if (alarm == null || alarm.day() == ClockInput.Day.NEXT) return phrase;
        var now = ZonedDateTime.now();
        return context.getString(alarm.canSet(now) ? R.string.confirm_alarm : R.string.confirm_manual_alarm,
                alarm.time().toString(), DATE.format(alarm.date(now)));
    }

    static boolean run(Context context, String phrase, Consumer<String> feedback) {
        if (!ClockInput.handles(phrase)) return false;
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        if (keyguard == null || keyguard.isKeyguardLocked()) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return true;
        }
        var now = ZonedDateTime.now();
        var alarm = ClockInput.requestedAlarm(phrase);
        if (alarm != null && alarm.day() == ClockInput.Day.TODAY && !alarm.time().isAfter(now.toLocalTime())) {
            feedback.accept(context.getString(R.string.clock_past));
            return true;
        }
        Intent intent = parse(phrase, alarm, now);
        if (intent == null) {
            feedback.accept(context.getString(R.string.clock_invalid));
            return true;
        }
        boolean manual = AlarmClock.ACTION_SHOW_ALARMS.equals(intent.getAction());
        String manualStep = manual ? context.getString(R.string.clock_manual_date,
                alarm.time().toString(), DATE.format(alarm.date(now))) : null;
        try {
            ComponentName target = intent.resolveActivity(context.getPackageManager());
            if (target == null || target.getPackageName().equals("android")
                    || !AppPolicy.canLaunch(context, target.getPackageName())) {
                feedback.accept(manual ? manualStep : context.getString(R.string.clock_unavailable));
                return true;
            }
            intent.setComponent(target);
            if (!manual) intent.putExtra(AlarmClock.EXTRA_SKIP_UI, true);
            if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (alarm != null && !manual && alarm.day() != ClockInput.Day.NEXT) {
                var current = ZonedDateTime.now();
                if (!alarm.date(now).equals(alarm.date(current)) || !alarm.canSet(current)) {
                    feedback.accept(context.getString(R.string.clock_check_date));
                    return true;
                }
            }
            context.startActivity(intent);
            if (manual) feedback.accept(manualStep);
            else if (alarm != null && alarm.day() != ClockInput.Day.NEXT) {
                feedback.accept(context.getString(R.string.clock_requested_date,
                        alarm.time().toString(), DATE.format(alarm.date(now))));
            } else feedback.accept(context.getString(R.string.clock_requested));
        } catch (ActivityNotFoundException | SecurityException error) {
            feedback.accept(manual ? manualStep : context.getString(R.string.clock_unavailable));
        }
        return true;
    }
}

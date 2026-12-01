package vn.jovi.assistant;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.provider.AlarmClock;

import java.util.function.Consumer;
import java.util.regex.Pattern;

final class ClockCommands {
    private static final Pattern ALARM_PREFIX = Pattern.compile("^(?:đặt báo thức|báo thức|set (?:an )?alarm)(?: (?:lúc|at))?\\b");
    private static final Pattern TIMER_PREFIX = Pattern.compile("^(?:hẹn giờ|đếm ngược|(?:set|start) (?:a )?timer)(?: (?:trong|for))?\\b");
    private static final Pattern ALARM_TIME = Pattern.compile("([0-9]{1,2})(?::([0-9]{2})| giờ(?: ([0-9]{1,2})(?: phút)?)?)");
    private static final Pattern TIMER_LENGTH = Pattern.compile("([0-9]{1,5}) (giây|phút|giờ|seconds?|minutes?|hours?)");

    static Intent parse(String command) {
        var alarm = ALARM_PREFIX.matcher(command);
        if (alarm.find()) {
            var time = ALARM_TIME.matcher(command.substring(alarm.end()).trim());
            if (!time.matches()) return null;
            int hour = Integer.parseInt(time.group(1));
            String minutes = time.group(2) == null ? time.group(3) : time.group(2);
            int minute = minutes == null ? 0 : Integer.parseInt(minutes);
            if (hour > 23 || minute > 59) return null;
            return new Intent(AlarmClock.ACTION_SET_ALARM)
                    .putExtra(AlarmClock.EXTRA_HOUR, hour).putExtra(AlarmClock.EXTRA_MINUTES, minute);
        }
        var timer = TIMER_PREFIX.matcher(command);
        if (!timer.find()) return null;
        var length = TIMER_LENGTH.matcher(command.substring(timer.end()).trim());
        if (!length.matches()) return null;
        int seconds = Integer.parseInt(length.group(1)) * switch (length.group(2)) {
            case "giờ", "hour", "hours" -> 3600;
            case "phút", "minute", "minutes" -> 60;
            default -> 1;
        };
        return seconds < 1 || seconds > 86400 ? null : new Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds);
    }

    static boolean run(Context context, String phrase, Consumer<String> feedback) {
        String command = CommandParser.command(phrase);
        if (!ALARM_PREFIX.matcher(command).find() && !TIMER_PREFIX.matcher(command).find()) return false;
        if (context.getSystemService(KeyguardManager.class).isKeyguardLocked()) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return true;
        }
        Intent intent = parse(command);
        if (intent == null) {
            feedback.accept(context.getString(R.string.clock_invalid));
            return true;
        }
        ComponentName target = intent.resolveActivity(context.getPackageManager());
        if (target == null || target.getPackageName().equals("android")
                || !AppPolicy.canLaunch(context, target.getPackageName())) {
            feedback.accept(context.getString(R.string.clock_unavailable));
            return true;
        }
        intent.setComponent(target).putExtra(AlarmClock.EXTRA_SKIP_UI, true);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            feedback.accept(context.getString(R.string.clock_requested));
        } catch (ActivityNotFoundException | SecurityException error) {
            feedback.accept(context.getString(R.string.clock_unavailable));
        }
        return true;
    }
}

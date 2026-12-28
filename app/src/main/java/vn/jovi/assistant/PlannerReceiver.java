package vn.jovi.assistant;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

public final class PlannerReceiver extends BroadcastReceiver {
    static final String CHANNEL = "planner_reminders";
    static final String TARGET = "planner_target";
    static final int ALERT = 2420;

    @Override public void onReceive(Context context, Intent intent) {
        if (!PolicyConsent.accepted(context)) return;
        String action = intent == null ? null : intent.getAction();
        if (!"vn.jovi.assistant.PLANNER_ALERT".equals(action)
                && !Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                && !Intent.ACTION_TIME_CHANGED.equals(action)
                && !Intent.ACTION_TIMEZONE_CHANGED.equals(action)) return;
        PendingResult pending = goAsync();
        Context app = context.getApplicationContext();
        PlannerStore.IO.execute(() -> {
            try {
                PlannerStore store = new PlannerStore(app);
                sync(app, store, store.read());
            } catch (Exception unavailable) {
                // Keep encrypted data intact. Try again after a transient Keystore or storage failure.
                try { schedule(app, System.currentTimeMillis() + 900_000L); }
                catch (RuntimeException ignored) { /* retry on next open or system event */ }
            } finally {
                pending.finish();
            }
        });
    }

    static boolean allowed(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                == PackageManager.PERMISSION_GRANTED) && manager.areNotificationsEnabled()
                && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    private static void schedule(Context context, long when) {
        AlarmManager manager = context.getSystemService(AlarmManager.class);
        PendingIntent alarm = PendingIntent.getBroadcast(context, ALERT, new Intent(context, PlannerReceiver.class).setAction("vn.jovi.assistant.PLANNER_ALERT"),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (when == Long.MAX_VALUE) manager.cancel(alarm);
        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, alarm);
    }

    // One alarm covers the entire list. Recompute from local dates whenever the device clock changes.
    static void sync(Context context, PlannerStore store, List<PlannerStore.Item> items) throws Exception {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(CHANNEL,
                context.getString(R.string.planner_alerts), NotificationManager.IMPORTANCE_DEFAULT);
        channel.setLockscreenVisibility(Notification.VISIBILITY_SECRET);
        manager.createNotificationChannel(channel);
        ZoneId zone = ZoneId.systemDefault();
        Instant now = Instant.now();
        long earliest = Long.MAX_VALUE;
        boolean changed = false;
        boolean enabled = allowed(context);
        for (PlannerStore.Item item : items) {
            if (item.done || !item.remind) continue;
            long latest = item.schedule.latest(now, zone);
            if (latest > item.delivered && enabled) {
                try {
                    post(context, manager, item.id);
                    item.delivered = latest;
                    changed = true;
                } catch (SecurityException revoked) {
                    enabled = false;
                }
            }
            LocalDateTime next = item.schedule.at(Math.max(latest, item.delivered) + 1);
            if (next != null) earliest = Math.min(earliest, next.atZone(zone).toInstant().toEpochMilli());
        }
        schedule(context, earliest);
        if (changed) store.write(items);
    }

    @SuppressLint("MissingPermission") // allowed() checks app and channel; permission revocation handled by caller.
    private static void post(Context context, NotificationManager manager, String id) {
        Intent intent = new Intent(context, PlannerActivity.class).setIdentifier(id).putExtra(TARGET, id);
        PendingIntent tap = PendingIntent.getActivity(context, ALERT, intent,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.jovi_launcher_monochrome)
                .setContentTitle(context.getString(R.string.planner_alerts))
                .setContentText(context.getString(R.string.planner_due))
                .setContentIntent(tap).setAutoCancel(true).setLocalOnly(true)
                .setCategory(Notification.CATEGORY_REMINDER).setVisibility(Notification.VISIBILITY_SECRET).build();
        manager.notify(id, ALERT, notification);
    }
}

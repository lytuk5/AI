package vn.jovi.assistant;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Microphone foreground services must be started from the visible activity after boot. */
public final class WakeBootReceiver extends BroadcastReceiver {
    private static final int REMINDER = 19;

    @Override public void onReceive(Context context, Intent intent) {
        if (intent != null && (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(intent.getAction()))) {
            remind(context);
        }
    }

    static boolean shouldRemind(boolean requested, boolean active, boolean allowed) {
        return requested && !active && allowed;
    }

    static void clear(Context context) {
        context.getSystemService(NotificationManager.class).cancel(REMINDER);
    }

    static void remind(Context context) {
        if (!PolicyConsent.accepted(context) || !shouldRemind(WakeService.requested(context), WakeService.enabled(),
                WakeService.notificationsAllowed(context))) {
            clear(context);
            return;
        }
        WakeService.createChannel(context);
        String prompt = context.getString(R.string.wake_resume_message);
        Notification notification = new Notification.Builder(context, "jovi_wake")
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentTitle(context.getString(R.string.wake_resume_title))
                .setContentText(prompt)
                .setStyle(new Notification.BigTextStyle().bigText(prompt))
                .setContentIntent(WakeService.openApp(context))
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                .build();
        try {
            context.getSystemService(NotificationManager.class).notify(REMINDER, notification);
        } catch (SecurityException revoked) {
            // Notification access may have been revoked between the check and the post.
        }
    }
}

package vn.jovi.assistant;

import android.app.Notification;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import androidx.core.app.NotificationCompat;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.regex.Pattern;

public final class MessageNotifications extends NotificationListenerService {
    private static WeakReference<MessageNotifications> connected = new WeakReference<>(null);
    private static final Pattern SECRET = Pattern.compile(
            "otp|passcode|one.time|verification|security code|your code|mã xác thực|mã xác minh|mã bảo mật|mật khẩu");

    @Override public void onListenerConnected() { connected = new WeakReference<>(this); }

    @Override public void onListenerDisconnected() {
        if (connected.get() == this) connected.clear();
    }

    static boolean available() { return connected.get() != null; }

    static String latest() {
        MessageNotifications service = connected.get();
        if (service == null) return null;
        StatusBarNotification[] notifications;
        try {
            notifications = service.getActiveNotifications();
        } catch (SecurityException error) {
            return null;
        }
        if (notifications == null) return null;
        String sms = Telephony.Sms.getDefaultSmsPackage(service);
        String latest = null;
        long newest = Long.MIN_VALUE;
        for (var item : notifications) {
            String name = item.getPackageName();
            String app = switch (name) {
                case "com.facebook.orca" -> "Messenger";
                case "com.zing.zalo" -> "Zalo";
                case "com.whatsapp" -> "WhatsApp";
                default -> name.equals(sms) ? "SMS" : null;
            };
            Notification notification = item.getNotification();
            if (app == null || item.getPostTime() <= newest || !AppAccess.allows(service, app)
                    || !AppPolicy.canLaunch(service, name)) continue;
            String candidate = preview(notification);
            if (candidate == null) continue;
            newest = item.getPostTime();
            latest = candidate;
        }
        return latest;
    }

    static String preview(Notification notification) {
        if (notification.visibility == Notification.VISIBILITY_SECRET
                || (notification.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return null;
        var extras = notification.extras;
        if (extras == null) return null;
        CharSequence body = extras.getCharSequence(Notification.EXTRA_TEXT);
        CharSequence title = extras.getCharSequence(Notification.EXTRA_TITLE);
        var style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification);
        if (style != null && !style.getMessages().isEmpty()) {
            var messages = style.getMessages();
            var message = messages.get(messages.size() - 1);
            var sender = message.getPerson();
            if (sender == null) return null;
            body = message.getText();
            title = sender.getName();
        } else if (!Notification.CATEGORY_MESSAGE.equals(notification.category)) {
            return null;
        }
        if (body == null || body.toString().trim().isEmpty()) return null;
        String candidate = title == null ? body.toString() : title + ". " + body;
        return SECRET.matcher(candidate.toLowerCase(Locale.ROOT)).find() ? null : candidate;
    }
}

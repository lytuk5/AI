package vn.jovi.assistant;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.Intent;
import android.os.Bundle;
import android.os.Build;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import androidx.core.app.NotificationCompat;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.regex.Pattern;

public final class MessageNotifications extends NotificationListenerService {
    private static WeakReference<MessageNotifications> connected = new WeakReference<>(null);
    private static ReplyTarget lastRead;
    private static final Pattern SECRET = Pattern.compile(
            "otp|passcode|one.time|verification|security code|your code|mã xác thực|mã xác minh|mã bảo mật|mật khẩu");

    @Override public void onListenerConnected() { connected = new WeakReference<>(this); }

    @Override public void onListenerDisconnected() {
        if (connected.get() == this) {
            connected.clear();
            lastRead = null;
        }
    }

    static boolean available() { return connected.get() != null; }

    static String latest() {
        lastRead = null;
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
            var title = notification.extras.getCharSequence(Notification.EXTRA_TITLE);
            lastRead = title == null ? null : new ReplyTarget(item.getKey(), name, item.getPostTime(), title.toString());
        }
        return latest;
    }

    record ReplyTarget(String key, String packageName, long posted, String conversation) {}

    static ReplyTarget replyTarget() {
        return replyAction(lastRead) == null ? null : lastRead;
    }

    private static Notification.Action replyAction(ReplyTarget target) {
        var service = connected.get();
        if (service == null || target == null) return null;
        try {
            var items = service.getActiveNotifications(new String[]{target.key()});
            if (items == null || items.length != 1) return null;
            var item = items[0];
            var notification = item.getNotification();
            var title = notification.extras == null ? null : notification.extras.getCharSequence(Notification.EXTRA_TITLE);
            if (!target.packageName().equals(item.getPackageName()) || item.getPostTime() != target.posted()
                    || title == null || !target.conversation().contentEquals(title)
                    || !AppPolicy.canLaunch(service, item.getPackageName())
                    || !AppPolicy.allowsKnownApp(service, item.getPackageName())
                    || preview(notification) == null || notification.actions == null) return null;
            Notification.Action result = null;
            for (var action : notification.actions) {
                var inputs = action.getRemoteInputs();
                if (action.getSemanticAction() != Notification.Action.SEMANTIC_ACTION_REPLY
                        || (Build.VERSION.SDK_INT >= 31 && action.isAuthenticationRequired())
                        || action.actionIntent == null
                        || !item.getPackageName().equals(action.actionIntent.getCreatorPackage())
                        || inputs == null || inputs.length != 1 || !inputs[0].getAllowFreeFormInput()) continue;
                if (result != null) return null;
                result = action;
            }
            return result;
        } catch (SecurityException failure) {
            return null;
        }
    }

    static boolean reply(ReplyTarget target, String text) {
        var action = replyAction(target);
        if (action == null) return false;
        var inputs = action.getRemoteInputs();
        var results = new Bundle();
        results.putCharSequence(inputs[0].getResultKey(), text);
        var intent = new Intent();
        RemoteInput.addResultsToIntent(inputs, intent, results);
        try {
            action.actionIntent.send(connected.get(), 0, intent);
            lastRead = null;
            return true;
        } catch (PendingIntent.CanceledException | SecurityException failure) {
            return false;
        }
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

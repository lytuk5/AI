package vn.jovi.assistant;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.provider.Telephony;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import androidx.core.app.NotificationCompat;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

public final class MessageNotifications extends NotificationListenerService {
    // NotificationListenerService callbacks, ReaderActivity and voice commands run on the main thread.
    private static WeakReference<MessageNotifications> connected = new WeakReference<>(null);
    private static final MessageReadSession session = new MessageReadSession();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Runnable expire = () -> {
        if (connected.get() == this) clearReplyTarget();
    };

    private final BroadcastReceiver invalidations = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (connected.get() != MessageNotifications.this) return;
            Read read = session.selected();
            if (read != null && (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())
                    || (intent.getData() != null
                    && read.packageName().equals(intent.getData().getSchemeSpecificPart())))) {
                clearReplyTarget();
            }
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener accessChanged = (prefs, key) -> {
        Read read = session.selected();
        if (connected.get() == this && read != null
                && (key == null || key.equals("initial_inventory") || key.equals("app." + read.packageName())
                    || key.equals(AppAccess.Scope.MESSAGES.key(read.packageName())))) {
            clearReplyTarget();
        }
    };

    @Override public void onCreate() {
        super.onCreate();
        observe(new IntentFilter(Intent.ACTION_SCREEN_OFF));
        var packages = new IntentFilter(Intent.ACTION_PACKAGE_REMOVED);
        packages.addAction(Intent.ACTION_PACKAGE_REPLACED);
        packages.addAction(Intent.ACTION_PACKAGE_CHANGED);
        packages.addDataScheme("package");
        observe(packages);
        getSharedPreferences("app_access", MODE_PRIVATE).registerOnSharedPreferenceChangeListener(accessChanged);
    }

    private void observe(IntentFilter filter) {
        androidx.core.content.ContextCompat.registerReceiver(this, invalidations, filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED);
    }

    @Override public void onListenerConnected() {
        clearReplyTarget();
        connected = new WeakReference<>(this);
    }

    @Override public void onListenerDisconnected() {
        if (connected.get() == this) {
            clearReplyTarget();
            connected.clear();
        }
    }

    @Override public void onDestroy() {
        onListenerDisconnected();
        main.removeCallbacks(expire);
        unregisterReceiver(invalidations);
        getSharedPreferences("app_access", MODE_PRIVATE).unregisterOnSharedPreferenceChangeListener(accessChanged);
        super.onDestroy();
    }

    @Override public void onNotificationPosted(StatusBarNotification item) { invalidateIfSelected(item); }
    @Override public void onNotificationRemoved(StatusBarNotification item) { invalidateIfSelected(item); }

    private void invalidateIfSelected(StatusBarNotification item) {
        var read = session.selected();
        if (connected.get() == this && read != null && item != null && read.key().equals(item.getKey())) {
            clearReplyTarget();
        }
    }

    static void clearReplyTarget() {
        var service = connected.get();
        if (service != null) service.main.removeCallbacks(service.expire);
        session.clear();
    }

    static boolean available() { return connected.get() != null; }

    private boolean accessible() {
        return WakeService.canHearCommand(this) && getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(this, MessageNotifications.class));
    }

    record Endpoint(PendingIntent intent, String resultKey) {}
    record Read(String key, String packageName, long posted, String app, String conversation,
                String text, Endpoint endpoint) {}
    record ReplyTarget(String key, String packageName, long posted, String app, String conversation, long readAt) {}

    record SummaryThread(String key, String label, String text) {
        @Override public String toString() { return "SummaryThread[redacted]"; }
    }

    // Only the foreground picker calls this. No reply capability or mutable session is created.
    static List<SummaryThread> summaryThreads(Context context) {
        var service = connected.get();
        try {
            if (service == null || !WakeService.canHearCommand(context) || !service.accessible())
                return Collections.emptyList();
            var items = service.getActiveNotifications();
            if (items == null) return Collections.emptyList();
            Arrays.sort(items, Comparator.nullsLast(Comparator.comparingLong(StatusBarNotification::getPostTime).reversed()));
            var threads = new ArrayList<SummaryThread>();
            for (var item : items) {
                if (item == null || threads.size() >= 25) break;
                try {
                    var thread = service.summaryThread(item);
                    if (thread != null) threads.add(thread);
                } catch (RuntimeException malformed) {
                    // Isolate malformed notification extras from other conversations.
                }
            }
            if (connected.get() == service && service.accessible()) return Collections.unmodifiableList(threads);
        } catch (RuntimeException unavailable) {
            // A disconnected listener or a revoked grant means no messages.
        }
        return Collections.emptyList();
    }

    private SummaryThread summaryThread(StatusBarNotification item) {
        String app = appName(item);
        if (app == null) return null;
        Notification notification = item.getNotification();
        // The same checks as the reader also apply to the most recent message.
        if (preview(notification) == null) return null;
        var style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification);
        var title = notification.extras.getCharSequence(Notification.EXTRA_TITLE);
        var turns = new ArrayList<Turn>();
        if (style != null && !style.getMessages().isEmpty()) {
            if (style.getConversationTitle() != null) title = style.getConversationTitle();
            for (var message : style.getMessages()) {
                var sender = message.getPerson();
                if (sender == null) continue; // Only attributed messages eligible for the reader.
                turns.add(new Turn(message.getTimestamp(), sender.getName(), message.getText()));
            }
        } else {
            turns.add(new Turn(item.getPostTime(), title, notification.extras.getCharSequence(Notification.EXTRA_TEXT)));
        }
        return formatThread(item.getKey(), app, title, turns);
    }

    record Turn(long time, CharSequence sender, CharSequence body) {}
    private static final Pattern BREAKS = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+");

    private static String inline(CharSequence value) {
        return value == null ? "" : BREAKS.matcher(value).replaceAll(" ").trim();
    }

    static SummaryThread formatThread(String key, String app, CharSequence title, List<Turn> turns) {
        if (key == null || turns.isEmpty() || turns.size() > 25) return null;
        String name = inline(title);
        String label = name.isEmpty() ? app : app + " · " + name;
        if (MessagePrivacy.protectedText(label) || (title != null && MessagePrivacy.protectedText(title.toString())))
            return null;
        var ordered = new ArrayList<>(turns);
        ordered.sort(Comparator.comparingLong(Turn::time));
        var text = new StringBuilder();
        for (var turn : ordered) {
            if (turn.body() == null || turn.body().length() > 3000 ||
                    (turn.sender() != null && turn.sender().length() > 3000)) return null;
            String body = inline(turn.body());
            if (body.isEmpty()) return null;
            String sender = inline(turn.sender());
            String line = sender.isEmpty() ? body : sender + ": " + body;
            // Check both representations, including secrets split by invisible formatting.
            if (MessagePrivacy.protectedText(line) || MessagePrivacy.protectedText(turn.body().toString())
                    || (turn.sender() != null && MessagePrivacy.protectedText(turn.sender().toString()))) return null;
            if (text.length() > 0) text.append('\n');
            text.append(line);
            if (text.length() > 60_000) return null;
        }
        return new SummaryThread(key, label, text.toString());
    }

    static Read latest(Runnable onInvalidated) {
        clearReplyTarget();
        var service = connected.get();
        if (service == null) return null;
        try {
            if (!service.accessible()) return null;
            var notifications = service.getActiveNotifications();
            if (notifications == null) return null;
            Read newest = null;
            for (var item : notifications) {
                if (item == null || (newest != null && item.getPostTime() <= newest.posted())) continue;
                try {
                    var candidate = service.snapshot(item);
                    if (candidate != null) newest = candidate;
                } catch (RuntimeException malformedNotification) {
                    // One invalid preview must not block other messages.
                }
            }
            if (newest != null) {
                session.begin(newest, onInvalidated);
                service.expireAfter(300_000L); // Also limit stalled TTS and an unattended preview.
            }
            return newest;
        } catch (RuntimeException malformedOrRemoved) {
            clearReplyTarget();
            return null;
        }
    }

    private void expireAfter(long millis) {
        main.removeCallbacks(expire);
        main.postDelayed(expire, millis);
    }

    private Read snapshot(StatusBarNotification item) {
        var app = appName(item);
        if (app == null) return null;
        var notification = item.getNotification();
        var candidate = preview(notification);
        if (candidate == null) return null;
        var title = notification.extras.getCharSequence(Notification.EXTRA_TITLE);
        var conversation = title == null ? null : title.toString();
        Endpoint endpoint = MessageDraft.validBody(conversation) ? replyEndpoint(item) : null;
        // In a group, the sender in the preview may differ from the conversation receiving the reply.
        if (endpoint != null && !candidate.startsWith(conversation + ". ")) {
            candidate = conversation + ". " + candidate;
        }
        return new Read(item.getKey(), item.getPackageName(), item.getPostTime(),
                app, conversation, app + ". " + candidate, endpoint);
    }

    private String appName(StatusBarNotification item) {
        if (!Process.myUserHandle().equals(item.getUser())) return null;
        String name = item.getPackageName();
        if (!AppPolicy.canReadMessages(this, name)) return null;
        if (name.equals(Telephony.Sms.getDefaultSmsPackage(this))) return "SMS";
        // Other messenger apps must publish a structured chat, not merely set CATEGORY_MESSAGE.
        if (!"com.facebook.orca".equals(name) && !"com.zing.zalo".equals(name) && !"com.whatsapp".equals(name)
                && NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(item.getNotification()) == null) {
            return null;
        }
        try {
            var pm = getPackageManager();
            var app = pm.getApplicationInfo(name, 0);
            String label = app.loadLabel(pm).toString();
            return MessageDraft.validBody(label) && !MessagePrivacy.protectedText(label) ? label : null;
        } catch (PackageManager.NameNotFoundException missing) {
            return null;
        }
    }

    private static Endpoint replyEndpoint(StatusBarNotification item) {
        var actions = item.getNotification().actions;
        if (actions == null) return null;
        Endpoint result = null;
        for (var action : actions) {
            if (action == null) continue;
            var inputs = action.getRemoteInputs();
            if (action.getSemanticAction() != Notification.Action.SEMANTIC_ACTION_REPLY
                    || (Build.VERSION.SDK_INT >= 31 && action.isAuthenticationRequired())
                    || action.actionIntent == null
                    || (Build.VERSION.SDK_INT >= 31 && action.actionIntent.isImmutable())
                    || !item.getPackageName().equals(action.actionIntent.getCreatorPackage())
                    || !Process.myUserHandle().equals(action.actionIntent.getCreatorUserHandle())
                    || inputs == null || inputs.length != 1 || inputs[0] == null
                    || !inputs[0].getAllowFreeFormInput()) continue;
            if (result != null) return null;
            result = new Endpoint(action.actionIntent, inputs[0].getResultKey());
        }
        return result;
    }

    // Require both the original read instance and unaltered notification, body and reply endpoint.
    static boolean current(Read read) {
        if (read == null || session.selected() != read) return false;
        var service = connected.get();
        try {
            if (service != null && service.accessible()) {
                var items = service.getActiveNotifications(new String[]{read.key()});
                if (items != null && items.length == 1 && read.equals(service.snapshot(items[0]))) return true;
            }
        } catch (RuntimeException changed) {
            // Permission, notification or application changed during selection.
        }
        clearReplyTarget();
        return false;
    }

    static boolean complete(Read read) {
        if (!current(read) || !session.complete(read, SystemClock.elapsedRealtime())) return false;
        if (session.selected() == null) clearReplyTarget();
        else connected.get().expireAfter(120_000L);
        return true;
    }

    static void discard(Read read) {
        if (read != null && session.selected() == read) clearReplyTarget();
    }

    static ReplyTarget replyTarget() {
        var target = session.target(SystemClock.elapsedRealtime());
        return target != null && current(session.selected()) ? target : null;
    }

    static boolean reply(ReplyTarget target, String text) {
        if (target == null || target != replyTarget()) return false;
        var service = connected.get();
        var endpoint = session.selected().endpoint();
        clearReplyTarget(); // Single use, including a failed or cancelled dispatch.
        if (service == null || endpoint == null || !MessageDraft.validBody(text)) return false;
        try {
            var inputs = new RemoteInput[]{new RemoteInput.Builder(endpoint.resultKey()).build()};
            var results = new Bundle();
            results.putCharSequence(endpoint.resultKey(), text);
            var intent = new Intent();
            RemoteInput.addResultsToIntent(inputs, intent, results);
            if (!service.accessible() || !AppPolicy.canReadMessages(service, target.packageName())
                    || !MessagePrivacy.fresh(SystemClock.elapsedRealtime(), target.readAt())) return false;
            endpoint.intent().send(service, 0, intent);
            return true;
        } catch (PendingIntent.CanceledException | RuntimeException failure) {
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
        if (title != null && MessagePrivacy.protectedText(title.toString())) return null;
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
        return candidate.length() > 3000 || MessagePrivacy.protectedText(candidate) ? null : candidate;
    }
}

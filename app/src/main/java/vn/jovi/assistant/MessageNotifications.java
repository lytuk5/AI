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
            if (read != null && (!PolicyConsent.accepted(context) || Intent.ACTION_SCREEN_OFF.equals(intent.getAction())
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
        if (connected.get() != this) return;
        if (!PolicyConsent.accepted(this)) {
            clearReplyTarget();
            return;
        }
        var read = session.selected();
        if (read != null && item != null && read.key().equals(item.getKey())) {
            clearReplyTarget();
        }
    }

    static void clearReplyTarget() {
        var service = connected.get();
        if (service != null) service.main.removeCallbacks(service.expire);
        session.clear();
    }

    static boolean available() {
        var service = connected.get();
        try {
            return service != null && service.accessible();
        } catch (RuntimeException disconnected) {
            return false;
        }
    }

    private boolean accessible() {
        return WakeService.canHearCommand(this) && getSystemService(NotificationManager.class)
                .isNotificationListenerAccessGranted(new ComponentName(this, MessageNotifications.class));
    }

    record Endpoint(PendingIntent intent, String resultKey) {
        @Override public String toString() { return "Endpoint[redacted]"; }
    }
    record Read(String key, String packageName, long posted, String app, String conversation,
                String text, Endpoint endpoint) {
        @Override public String toString() { return "Read[redacted]"; }
    }
    record ReplyTarget(String key, String packageName, long posted, String app, String conversation, long readAt) {
        @Override public String toString() { return "ReplyTarget[redacted]"; }
    }

    record SummaryThread(String key, String label, String text) {
        @Override public String toString() { return "SummaryThread[redacted]"; }
    }

    // Keep only metadata for unselected conversations. Never cache the entire inbox in Compose.
    record SummaryChoice(String key, String packageName, long posted, String label) {
        @Override public String toString() { return "SummaryChoice[redacted]"; }
    }

    static List<SummaryChoice> summaryChoices(Context context) {
        var service = connected.get();
        try {
            if (service == null || !WakeService.canHearCommand(context) || !service.accessible())
                return Collections.emptyList();
            var items = service.getActiveNotifications();
            if (items == null) return Collections.emptyList();
            Arrays.sort(items, Comparator.nullsLast(Comparator.comparingLong(StatusBarNotification::getPostTime).reversed()));
            var threads = new ArrayList<SummaryChoice>();
            for (var item : items) {
                if (item == null || threads.size() >= 25) break;
                try {
                    var thread = service.summaryThread(item);
                    if (thread != null) {
                        threads.add(new SummaryChoice(thread.key(), item.getPackageName(), item.getPostTime(), thread.label()));
                    }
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

    static boolean choicesCurrent(List<SummaryChoice> choices) {
        var service = connected.get();
        try {
            if (service == null || !service.accessible()) return false;
            var pending = new java.util.HashMap<String, SummaryChoice>();
            var approved = new java.util.HashSet<String>();
            for (var choice : choices) {
                if (approved.add(choice.packageName()) && !AppPolicy.canReadMessages(service, choice.packageName()))
                    return false;
                pending.put(choice.key(), choice);
            }
            var notifications = service.getActiveNotifications(pending.keySet().toArray(new String[0]));
            if (notifications == null) return false;
            for (var item : notifications) {
                if (item == null) return false;
                var choice = pending.remove(item.getKey());
                if (choice == null || !choice.packageName().equals(item.getPackageName())
                        || choice.posted() != item.getPostTime()) return false;
            }
            return pending.isEmpty() && connected.get() == service && service.accessible();
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    // Recheck just the selected notification, including its current app access and post time.
    static SummaryThread summaryFor(Context context, SummaryChoice choice) {
        var service = connected.get();
        try {
            if (service == null || choice == null || !WakeService.canHearCommand(context)
                    || !service.accessible()) return null;
            var items = service.getActiveNotifications(new String[]{choice.key()});
            if (items == null || items.length != 1 || items[0] == null
                    || !choice.packageName().equals(items[0].getPackageName())
                    || items[0].getPostTime() != choice.posted()) return null;
            var thread = service.summaryThread(items[0]);
            if (thread != null && thread.key().equals(choice.key()) && thread.label().equals(choice.label())
                    && connected.get() == service && service.accessible()) return thread;
        } catch (RuntimeException removed) {
            // Disconnected listener or a notification that changed while being read.
        }
        return null;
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
            String previous = historyTail(style);
            int skippedContext = previous == null ? 0 : 4;
            for (var message : style.getMessages()) {
                var sender = message.getPerson();
                // formatThread checks attributed messages in chronological order. Only
                // repeat the boundary check where it would miss history or an outgoing turn.
                if (sender == null) skippedContext = 4;
                else if (skippedContext > 0) {
                    if (MessagePrivacy.protectedPair(previous, message.getText())) return null;
                    skippedContext--;
                }
                previous = MessagePrivacy.appendContext(previous, message.getText());
                if (sender == null) continue; // Only attributed messages eligible for the reader.
                turns.add(new Turn(message.getTimestamp(), sender.getName(), message.getText()));
            }
        } else {
            turns.add(new Turn(item.getPostTime(), title, notification.extras.getCharSequence(Notification.EXTRA_TEXT)));
        }
        return formatThread(item.getKey(), app, title, turns);
    }

    record Turn(long time, CharSequence sender, CharSequence body) {
        @Override public String toString() { return "Turn[redacted]"; }
    }
    private static final Pattern BREAKS = Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]+");

    private static String inline(CharSequence value) {
        return value == null ? "" : BREAKS.matcher(value).replaceAll(" ").trim();
    }

    static SummaryThread formatThread(String key, String app, CharSequence title, List<Turn> turns) {
        if (key == null || app == null || turns == null || turns.isEmpty() || turns.size() > 25
                || (title != null && title.length() > 3000)) return null;
        for (var turn : turns) if (turn == null) return null;
        String name = inline(title);
        String label = name.isEmpty() ? app : app + " · " + name;
        if (MessagePrivacy.protectedText(label) || (title != null && MessagePrivacy.protectedText(title.toString())))
            return null;
        var ordered = new ArrayList<>(turns);
        ordered.sort(Comparator.comparingLong(Turn::time));
        var text = new StringBuilder();
        String previous = null;
        for (var turn : ordered) {
            if (turn.body() == null || turn.body().length() > 3000 ||
                    (turn.sender() != null && turn.sender().length() > 3000)) return null;
            String body = inline(turn.body());
            if (body.isEmpty()) return null;
            String sender = inline(turn.sender());
            String line = sender.isEmpty() ? body : sender + ": " + body;
            // Check both representations, including secrets split by invisible formatting.
            if (MessagePrivacy.protectedPair(previous, turn.body()) || MessagePrivacy.protectedText(line)
                    || MessagePrivacy.protectedText(turn.body().toString())
                    || (turn.sender() != null && MessagePrivacy.protectedText(turn.sender().toString()))) return null;
            previous = MessagePrivacy.appendContext(previous, turn.body());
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
            if (connected.get() != service || !service.accessible()) return null;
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
        var style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification);
        boolean group = style != null && style.isGroupConversation();
        CharSequence groupName = style == null ? null : style.getConversationTitle();
        Endpoint endpoint = reviewedConversation(conversation, group, groupName) ? replyEndpoint(item) : null;
        // In a group, the sender in the preview may differ from the conversation receiving the reply.
        if (endpoint != null && !candidate.startsWith(conversation + ". ")) {
            candidate = conversation + ". " + candidate;
        }
        String spoken = app + ". " + candidate;
        if (MessagePrivacy.protectedText(spoken)) return null;
        return new Read(item.getKey(), item.getPackageName(), item.getPostTime(), app, conversation, spoken, endpoint);
    }

    // A preview can name the last sender even when the actual destination is a group.
    // Keep reading available but disallow a voice reply unless the group itself is named.
    static boolean reviewedConversation(String title, boolean group, CharSequence groupName) {
        if (!MessageDraft.validBody(title) || MessagePrivacy.protectedText(title)) return false;
        if (groupName == null) return !group;
        return title.contentEquals(groupName);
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
                    || !MessageDraft.validBody(inputs[0].getResultKey())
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

    private static String historyTail(NotificationCompat.MessagingStyle style) {
        String previous = null;
        var history = style.getHistoricMessages();
        for (int i = Math.max(0, history.size() - 4); i < history.size(); i++)
            previous = MessagePrivacy.appendContext(previous, history.get(i).getText());
        return previous;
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
            if (style.getConversationTitle() != null
                    && MessagePrivacy.protectedText(style.getConversationTitle().toString())) return null;
            var messages = style.getMessages();
            var message = messages.get(messages.size() - 1);
            String previous = messages.size() <= 4 ? historyTail(style) : null;
            for (int i = Math.max(0, messages.size() - 5); i < messages.size() - 1; i++)
                previous = MessagePrivacy.appendContext(previous, messages.get(i).getText());
            if (MessagePrivacy.protectedPair(previous, message.getText())) return null;
            var sender = message.getPerson();
            if (sender == null) return null;
            body = message.getText();
            title = sender.getName();
        } else if (!Notification.CATEGORY_MESSAGE.equals(notification.category)) {
            return null;
        }
        if (body == null || body.length() > 3000 || body.toString().trim().isEmpty()
                || MessagePrivacy.protectedText(body.toString())
                || (title != null && MessagePrivacy.protectedText(title.toString()))) return null;
        String candidate = title == null ? body.toString() : title + ". " + body;
        return candidate.length() > 3000 || MessagePrivacy.protectedText(candidate) ? null : candidate;
    }
}

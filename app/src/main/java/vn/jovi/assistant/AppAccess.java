package vn.jovi.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.Application;
import android.app.AlertDialog;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Bundle;
import android.provider.AlarmClock;
import android.view.WindowManager;

import java.lang.ref.WeakReference;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

/** Consent applies to one installation, not to a package name reused after uninstall. */
final class AppAccess {
    private static final String INITIALIZED = "initial_inventory";
    private static final String CHANNEL = "app_review";
    private static final int NOTICE = 1473;
    private static final java.util.concurrent.ExecutorService SCAN = Executors.newSingleThreadExecutor();
    private static WeakReference<Activity> foreground = new WeakReference<>(null);
    private static WeakReference<AlertDialog> showing = new WeakReference<>(null);
    private static boolean observesLifecycle;
    private static BroadcastReceiver receiver;

    private record Entry(String name, String label, long installed, long decision) {
        boolean pending() { return decision == 0; }
        String display() { return label + "\n" + name; }
    }

    private static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("app_access", Context.MODE_PRIVATE);
    }

    // Positive time = allowed, negative = denied. Missing or stale decisions stay pending.
    static long decision(long installed, long saved, boolean initial, boolean excluded) {
        if (installed <= 0) return 0;
        if (excluded) return -installed;
        if (saved == installed || saved == -installed) return saved;
        return initial ? installed : 0;
    }

    enum Scope {
        SCREEN(R.string.access_screen), CONTROL(R.string.access_control), MESSAGES(R.string.access_messages);

        final int title;
        Scope(int title) { this.title = title; }
        String key(String name) { return "scope." + name() + "." + name; }
    }

    static boolean granted(long installed, long launch, long scope) {
        return installed > 0 && installed == launch && installed == scope;
    }

    static boolean permitted(Context context, String name, Scope scope) {
        var prefs = preferences(context);
        try {
            long installed = context.getPackageManager().getPackageInfo(name, 0).firstInstallTime;
            return granted(installed, prefs.getLong("app." + name, 0), prefs.getLong(scope.key(name), 0));
        } catch (PackageManager.NameNotFoundException | SecurityException error) {
            return false;
        }
    }

    static boolean allowed(Context context, PackageInfo pkg) {
        var prefs = preferences(context);
        return pkg.firstInstallTime > 0 && prefs.getBoolean(INITIALIZED, false)
                && prefs.getLong("app." + pkg.packageName, 0) == pkg.firstInstallTime;
    }

    static void initialize(Context context) {
        Context app = context.getApplicationContext();
        if (!preferences(app).getBoolean(INITIALIZED, false)) SCAN.execute(() -> inventory(app));
    }

    private static List<Entry> inventory(Context context) {
        var prefs = preferences(context);
        var legacy = prefs.getStringSet("blocked_apps", Collections.emptySet());
        boolean initial = !prefs.getBoolean(INITIALIZED, false);
        var manager = context.getPackageManager();
        Map<String, List<ResolveInfo>> apps = new HashMap<>();
        Intent[] queries = {
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                new Intent(AlarmClock.ACTION_SET_ALARM), new Intent(AlarmClock.ACTION_SET_TIMER),
                AppPolicy.smsIntent()
        };
        for (var intent : queries) {
            for (var result : manager.queryIntentActivities(intent, 0)) {
                var activity = result.activityInfo;
                if (activity != null && activity.exported && !activity.packageName.equals(context.getPackageName())
                        && !activity.packageName.equals("android")) {
                    apps.computeIfAbsent(activity.packageName, key -> new ArrayList<>()).add(result);
                }
            }
        }
        var edit = prefs.edit();
        List<Entry> available = new ArrayList<>();
        for (var pair : apps.entrySet()) {
            String name = pair.getKey();
            String key = "app." + name;
            try {
                var pkg = manager.getPackageInfo(name, 0);
                var app = pkg.applicationInfo;
                if (app == null || !app.enabled || pkg.firstInstallTime <= 0) continue;
                boolean restricted = AppPolicy.financial(manager, app, pair.getValue());
                long saved = prefs.getLong(key, 0);
                long choice = decision(pkg.firstInstallTime, saved, initial,
                        restricted || (initial && legacy.contains(name)));
                if (saved != choice) edit.putLong(key, choice);
                if (restricted) continue;
                String label = app.loadLabel(manager).toString().replaceAll("[\\p{Cf}\\p{Cc}\\p{Zl}\\p{Zp}]", " ").trim();
                if (label.length() > 80) label = label.substring(0, 80) + "…";
                available.add(new Entry(name, label, pkg.firstInstallTime, choice));
            } catch (PackageManager.NameNotFoundException | SecurityException ignored) {
                // Uninstalled or no longer visible midway through this scan.
            }
        }
        if (initial) edit.putBoolean(INITIALIZED, true).remove("blocked_apps");
        edit.apply();
        var byLabel = Collator.getInstance();
        available.sort((a, b) -> a.pending() == b.pending()
                ? byLabel.compare(a.label, b.label) : Boolean.compare(b.pending(), a.pending()));
        return available;
    }

    static void review(Activity activity) {
        if (!observesLifecycle) {
            observesLifecycle = true;
            activity.getApplication().registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
                @Override public void onActivityPaused(Activity owner) {
                    if (foreground.get() == owner) foreground.clear();
                }
                @Override public void onActivityDestroyed(Activity owner) {
                    var dialog = showing.get();
                    if (dialog != null && dialog.getOwnerActivity() == owner) dialog.dismiss();
                }
                @Override public void onActivityStarted(Activity owner) {}
                @Override public void onActivityStopped(Activity owner) {}
                @Override public void onActivityCreated(Activity owner, Bundle state) {}
                @Override public void onActivityResumed(Activity owner) {}
                @Override public void onActivitySaveInstanceState(Activity owner, Bundle state) {}
            });
        }
        foreground = new WeakReference<>(activity);
        scan(activity, false);
    }

    static void manage(Activity activity) {
        foreground = new WeakReference<>(activity);
        scan(activity, true);
    }

    static void chooseScope(Activity activity) {
        var scopes = Scope.values();
        String[] choices = new String[scopes.length];
        for (int i = 0; i < choices.length; i++) choices[i] = activity.getString(scopes[i].title);
        new AlertDialog.Builder(activity).setTitle(R.string.access_details)
                .setItems(choices, (dialog, which) -> {
                    foreground = new WeakReference<>(activity);
                    scan(activity, true, scopes[which]);
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private static void scan(Activity activity, boolean manage) {
        scan(activity, manage, null);
    }

    private static void scan(Activity activity, boolean manage, Scope scope) {
        SCAN.execute(() -> {
            var apps = inventory(activity.getApplicationContext());
            if (!manage) apps.removeIf(app -> !app.pending());
            if (scope != null) {
                apps.removeIf(app -> app.decision <= 0 || !AppPolicy.canInteract(activity, app.name));
            }
            activity.runOnUiThread(() -> {
                if (activity.isDestroyed() || activity.isFinishing() || foreground.get() != activity
                        || activity.getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
                if (apps.isEmpty() && !manage) return;
                var previous = showing.get();
                if (previous != null && previous.isShowing() && previous.getOwnerActivity() == activity) return;
                activity.getSystemService(NotificationManager.class).cancel(NOTICE);
                show(activity, apps, manage, scope);
            });
        });
    }

    private static void show(Activity activity, List<Entry> apps, boolean manage, Scope scope) {
        var builder = new AlertDialog.Builder(activity);
        if (!manage && apps.size() == 1) {
            var app = apps.get(0);
            Scope[] scopes = Scope.values();
            boolean[] grants = new boolean[scopes.length];
            String[] labels = new String[grants.length];
            for (int i = 0; i < labels.length; i++) labels[i] = activity.getString(scopes[i].title);
            builder.setTitle(activity.getString(R.string.access_new_title, app.display()))
                    .setMultiChoiceItems(labels, grants, (d, index, checked) -> grants[index] = checked)
                    .setPositiveButton(R.string.app_access_allow, (d, i) -> {
                        save(activity, apps, new boolean[]{true});
                        for (int k = 0; k < scopes.length; k++) {
                            if (grants[k]) saveScope(activity, apps, scopes[k], new boolean[]{true});
                        }
                    })
                    .setNegativeButton(R.string.app_access_deny, (d, i) -> save(activity, apps, new boolean[]{false}))
                    .setNeutralButton(R.string.app_access_later, null);
        } else {
            String[] labels = new String[apps.size()];
            boolean[] checked = new boolean[apps.size()];
            for (int i = 0; i < apps.size(); i++) {
                var app = apps.get(i);
                labels[i] = app.pending() ? activity.getString(R.string.app_access_waiting, app.display()) : app.display();
                checked[i] = scope == null ? app.decision > 0
                        : preferences(activity).getLong(scope.key(app.name), 0) == app.installed;
            }
            var heading = new android.widget.TextView(activity);
            int inset = Math.round(20 * activity.getResources().getDisplayMetrics().density);
            heading.setPadding(inset, inset, inset, inset / 2);
            heading.setTextSize(17);
            if (scope == null) heading.setText(manage ? R.string.app_access_manage_hint : R.string.app_access_choose);
            else heading.setText(activity.getString(R.string.access_scope_hint, activity.getString(scope.title)));
            builder.setCustomTitle(heading)
                    .setMultiChoiceItems(labels, checked, (d, i, chosen) -> checked[i] = chosen)
                    .setPositiveButton(R.string.app_access_save, (d, i) -> {
                        if (scope == null) save(activity, apps, checked);
                        else saveScope(activity, apps, scope, checked);
                    })
                    .setNegativeButton(android.R.string.cancel, null);
        }
        var dialog = builder.create();
        dialog.setOwnerActivity(activity);
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d -> {
            if (showing.get() == dialog) showing.clear();
        });
        showing = new WeakReference<>(dialog);
        dialog.show();
        if (dialog.getListView() != null) dialog.getListView().setFilterTouchesWhenObscured(true);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }

    private static boolean canSave(Activity activity) {
        var lock = activity.getSystemService(KeyguardManager.class);
        return !activity.isFinishing() && !activity.isDestroyed() && foreground.get() == activity
                && lock != null && !lock.isKeyguardLocked() && !lock.isDeviceLocked();
    }

    private static void saveScope(Activity activity, List<Entry> apps, Scope scope, boolean[] answers) {
        if (!canSave(activity)) return;
        var prefs = preferences(activity);
        var edit = prefs.edit();
        for (int i = 0; i < apps.size(); i++) {
            var app = apps.get(i);
            if (answers[i] && prefs.getLong("app." + app.name, 0) == app.installed) {
                edit.putLong(scope.key(app.name), app.installed);
            } else edit.remove(scope.key(app.name));
        }
        edit.apply();
    }

    private static void save(Activity activity, List<Entry> apps, boolean[] answers) {
        if (!canSave(activity)) return;
        var edit = preferences(activity).edit();
        for (int i = 0; i < apps.size(); i++) {
            var app = apps.get(i);
            if (app.pending() || answers[i] != (app.decision > 0)) {
                // Bind to precisely the installation shown, even if another has replaced it.
                edit.putLong("app." + app.name, answers[i] ? app.installed : -app.installed);
                for (Scope scope : Scope.values()) edit.remove(scope.key(app.name));
            }
        }
        edit.apply();
        activity.getSystemService(NotificationManager.class).cancel(NOTICE);
    }

    static void watch(Service service) {
        if (receiver != null) return;
        var filter = new IntentFilter(Intent.ACTION_PACKAGE_ADDED);
        filter.addDataScheme("package");
        receiver = new BroadcastReceiver() {
            @Override public void onReceive(Context context, Intent intent) {
                if (Intent.ACTION_PACKAGE_ADDED.equals(intent.getAction())
                        && !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                    checkNewApps(context.getApplicationContext());
                }
            }
        };
        if (Build.VERSION.SDK_INT >= 33) service.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
        else service.registerReceiver(receiver, filter);
        checkNewApps(service.getApplicationContext());
    }

    static void unwatch(Service service) {
        if (receiver == null) return;
        service.unregisterReceiver(receiver);
        receiver = null;
    }

    private static void checkNewApps(Context context) {
        SCAN.execute(() -> {
            if (!preferences(context).getBoolean(INITIALIZED, false)) return;
            var apps = inventory(context);
            apps.removeIf(app -> !app.pending());
            if (apps.isEmpty()) return;
            context.getMainExecutor().execute(() -> {
                Activity active = foreground.get();
                if (active != null && active.hasWindowFocus()) review(active);
                else notifyPending(context);
            });
        });
    }

    private static void notifyPending(Context context) {
        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) return;
        var notifications = context.getSystemService(NotificationManager.class);
        if (!notifications.areNotificationsEnabled()) return;
        notifications.createNotificationChannel(new NotificationChannel(CHANNEL,
                context.getString(R.string.app_access_new), NotificationManager.IMPORTANCE_DEFAULT));
        var intent = new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        var open = PendingIntent.getActivity(context, NOTICE, intent, PendingIntent.FLAG_IMMUTABLE);
        var notification = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(context.getString(R.string.app_access_new))
                .setContentText(context.getString(R.string.app_access_notification))
                .setVisibility(Notification.VISIBILITY_PRIVATE)
                .setContentIntent(open).setOnlyAlertOnce(true).setAutoCancel(true).build();
        notifications.notify(NOTICE, notification);
    }
}

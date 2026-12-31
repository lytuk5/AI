package vn.jovi.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.concurrent.Executors;

final class AppNicknames {
    private static final String STORE = "launcher_aliases";
    private static final java.util.concurrent.ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private record Entry(String label, String pkg, String key) {}

    static String key(Context c, String pkg) {
        try {
            return pkg + ":" + c.getPackageManager().getPackageInfo(pkg, 0).firstInstallTime;
        } catch (PackageManager.NameNotFoundException | SecurityException e) {
            return "";
        }
    }

    static String get(Context c, String pkg) {
        return c.getSharedPreferences(STORE, 0).getString(key(c, pkg), "");
    }

    // Look up only saved aliases with the requested name. Validate their
    // installation time before use, instead of querying every app on the phone.
    static java.util.Set<String> matching(Context context, String foldedLabel) {
        var matches = new HashSet<String>();
        var prefs = context.getSharedPreferences(STORE, 0);
        for (var item : prefs.getAll().entrySet()) {
            int separator = item.getKey().lastIndexOf(':');
            if (separator <= 0 || !(item.getValue() instanceof String nickname)
                    || !AppPolicy.foldLabel(nickname).equals(foldedLabel)) continue;
            String pkg = item.getKey().substring(0, separator);
            if (item.getKey().equals(key(context, pkg))) matches.add(pkg);
        }
        return matches;
    }

    static void manage(Activity a) {
        WORKER.execute(() -> {
            var entries = new ArrayList<Entry>();
            var seen = new HashSet<String>();
            var pm = a.getPackageManager();
            var intent = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (var item : pm.queryIntentActivities(intent, 0)) {
                if (item.activityInfo == null || !item.activityInfo.exported) continue;
                String pkg = item.activityInfo.packageName;
                if (!seen.add(pkg) || !AppPolicy.canLaunch(a, pkg)) continue;
                String name = WebSummary.clean(item.loadLabel(pm).toString());
                String nick = get(a, pkg);
                entries.add(new Entry(name + (nick.isEmpty() ? "" : "  ·  " + nick), pkg, key(a, pkg)));
            }
            entries.sort((x,y) -> x.label.compareToIgnoreCase(y.label));
            a.runOnUiThread(() -> {
                if (a.isFinishing() || a.isDestroyed() || !a.hasWindowFocus() || !WakeService.canHearCommand(a)) return;
                if (entries.isEmpty()) {
                    Toast.makeText(a, R.string.app_no_approved, Toast.LENGTH_LONG).show();
                    return;
                }
                String[] choices = new String[entries.size()];
                for (int i=0; i<choices.length; i++) choices[i] = entries.get(i).label + "\n" + entries.get(i).pkg;
                var dialog = new AlertDialog.Builder(a).setTitle(R.string.nickname_title)
                        .setItems(choices, (d,i) -> edit(a,entries.get(i)))
                        .setNegativeButton(android.R.string.cancel, null).create();
                dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
                dialog.show();
            });
        });
    }

    private static void edit(Activity a, Entry e) {
        if (!WakeService.canHearCommand(a) || !AppPolicy.canLaunch(a, e.pkg)) return;
        var box = new EditText(a);
        box.setSingleLine();
        box.setImportantForAutofill(android.view.View.IMPORTANT_FOR_AUTOFILL_NO);
        box.setSaveEnabled(false);
        box.setText(get(a, e.pkg));
        var dialog = new AlertDialog.Builder(a).setTitle(e.label).setMessage(R.string.nickname_hint)
                .setView(box).setPositiveButton(android.R.string.ok, null)
                .setNegativeButton(android.R.string.cancel, null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.show();
        var save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        save.setFilterTouchesWhenObscured(true);
        save.setOnClickListener(v -> {
            String name = AppPolicy.normalizeLabel(box.getText().toString());
            if (!name.isEmpty() && (!AppNames.safe(name) || name.length()>32
                    || !CommandSession.simpleLaunch("open " + name))) {
                box.setError(a.getString(R.string.nickname_invalid));
                return;
            }
            if (WakeService.canHearCommand(a) && !e.key.isEmpty() && e.key.equals(key(a,e.pkg))
                    && AppPolicy.canLaunch(a,e.pkg)) {
                var prefs = a.getSharedPreferences(STORE, 0).edit();
                if (name.isEmpty()) prefs.remove(e.key);
                else prefs.putString(e.key, name);
                prefs.apply();
            }
            dialog.dismiss();
        });
    }
}

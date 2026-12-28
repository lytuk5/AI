package vn.jovi.assistant;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.activity.ComponentActivity;

/** The notice is local and versioned. It never grants an Android permission. */
final class PolicyConsent {
    static final int VERSION = 4;
    private static final String KEY = "accepted_version";

    private PolicyConsent() {}

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("jovi_policy", Context.MODE_PRIVATE);
    }

    static boolean accepted(Context context) {
        return store(context).getInt(KEY, 0) == VERSION;
    }

    /** Keep the original activity and any temporary share URI grant during review. */
    static boolean showIfNeeded(ComponentActivity host) {
        if (accepted(host)) return false;
        PolicyScreen.show(host, false, () -> {
            if (host.isFinishing() || host.isDestroyed()) return;
            store(host).edit().putInt(KEY, VERSION)
                    .putLong("accepted_at_ms", System.currentTimeMillis()).apply();
            // Recompute reminders skipped during upgrade while the policy gate was closed.
            host.sendBroadcast(new android.content.Intent(host, PlannerReceiver.class)
                    .setAction("vn.jovi.assistant.PLANNER_ALERT"));
            host.recreate();
        });
        return true;
    }
}

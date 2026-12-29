package vn.jovi.assistant;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.os.SystemClock;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.Toast;

/**
 * Optional local settings lock. A successful prompt can only open this panel or change
 * its lock setting. It cannot approve a queued command, call or message.
 */
final class PrivateGate {
    private static final String KEY = "protected_settings";
    private final Activity activity;
    private final LinearLayout panel;
    private final Button button;
    private final CheckBox protection;
    private final SharedPreferences prefs;
    private final KeyguardManager keyguard;
    private CancellationSignal current;
    private long deadline;
    private boolean resumed;
    private Runnable pending;

    PrivateGate(Activity activity, LinearLayout panel, Button button) {
        this.activity = activity;
        this.panel = panel;
        this.button = button;
        prefs = activity.getSharedPreferences(KEY, Context.MODE_PRIVATE);
        keyguard = activity.getSystemService(KeyguardManager.class);
        protection = new CheckBox(activity);
        protection.setText(R.string.protect_settings);
        protection.setFilterTouchesWhenObscured(true);
        protection.setChecked(locked());
        panel.addView(protection, 0, new LinearLayout.LayoutParams(-1, -2));
        protection.setOnClickListener(v -> {
            boolean requested = protection.isChecked();
            protection.setChecked(locked());
            if (requested == locked()) return;
            authenticate(() -> {
                prefs.edit().putBoolean(KEY, requested).apply();
                protection.setChecked(requested);
                show(true);
            });
        });
        if (locked()) show(false);
        button.setFilterTouchesWhenObscured(true);
        button.setOnClickListener(v -> {
            if (panel.getVisibility() == View.VISIBLE) show(false);
            else if (!locked()) show(true);
            else authenticate(() -> show(true));
        });
    }

    void openProfile(Runnable edit) {
        if (!resumed || !WakeService.canHearCommand(activity)) return;
        Runnable open = () -> {
            show(true);
            edit.run();
        };
        if (locked() && panel.getVisibility() != View.VISIBLE) authenticate(open);
        else open.run();
    }

    private boolean locked() {
        return prefs.getBoolean(KEY, false);
    }

    private void show(boolean expanded) {
        panel.setVisibility(expanded ? View.VISIBLE : View.GONE);
        button.setText(expanded ? R.string.home_settings_hide : R.string.home_settings_show);
    }

    private void notice() {
        Toast.makeText(activity, R.string.gate_unavailable, Toast.LENGTH_LONG).show();
    }

    @SuppressWarnings("deprecation")
    private void authenticate(Runnable action) {
        if (current != null || !resumed || !WakeService.canHearCommand(activity)) return;
        if (keyguard == null || !keyguard.isDeviceSecure()) {
            notice();
            return;
        }
        var signal = new CancellationSignal();
        current = signal;
        deadline = SystemClock.elapsedRealtime() + 45_000;
        button.setEnabled(false);
        protection.setEnabled(false);
        button.postDelayed(expire, 45_000);
        try {
            var builder = new BiometricPrompt.Builder(activity)
                    .setTitle(activity.getString(R.string.gate_title))
                    .setConfirmationRequired(true);
            if (Build.VERSION.SDK_INT >= 30) {
                builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL);
            } else {
                builder.setDeviceCredentialAllowed(true);
            }
            builder.build().authenticate(signal, activity.getMainExecutor(),
                    new BiometricPrompt.AuthenticationCallback() {
                        @Override public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                            if (current != signal || signal.isCanceled()) return;
                            pending = action;
                            finishIfResumed();
                        }

                        @Override public void onAuthenticationError(int error, CharSequence message) {
                            if (current == signal) reset();
                        }
                    });
        } catch (RuntimeException unavailable) {
            reset();
            notice();
        }
    }

    // The Android 10 device credential screen can stop the caller. Only update the UI
    // after it returns, for the same Activity and within the original time window.
    private void finishIfResumed() {
        if (!resumed || pending == null) return;
        Runnable action = pending;
        reset();
        if (!activity.isFinishing() && !activity.isDestroyed() && keyguard.isDeviceSecure()
                && SystemClock.elapsedRealtime() < deadline && WakeService.canHearCommand(activity)) {
            action.run();
        }
    }

    private void reset() {
        button.removeCallbacks(expire);
        current = null;
        pending = null;
        button.setEnabled(true);
        protection.setEnabled(true);
    }

    private final Runnable expire = this::destroy;

    void resume() {
        resumed = true;
        finishIfResumed();
    }

    void stop() {
        resumed = false;
        if (locked()) show(false);
    }

    void destroy() {
        CancellationSignal signal = current;
        reset();
        if (signal != null) signal.cancel();
    }
}

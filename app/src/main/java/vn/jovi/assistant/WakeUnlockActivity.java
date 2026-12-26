package vn.jovi.assistant;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.widget.TextView;

public final class WakeUnlockActivity extends Activity {
    private static final String EXPIRES = "unlock_expires";
    private static final long WINDOW_MS = 30000;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private long deadline;
    private boolean requestedUnlock;
    private boolean holdingWake;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        long now = SystemClock.elapsedRealtime();
        deadline = state == null ? now + WINDOW_MS : state.getLong(EXPIRES, 0);
        if (!isFresh(now, deadline) || !stillAllowed(this)) {
            finish();
            return;
        }
        WakeService.pauseForCommand();
        holdingWake = true;
        setShowWhenLocked(true);
        setTurnScreenOn(true);
        var notice = new TextView(this);
        notice.setGravity(Gravity.CENTER);
        notice.setTextSize(20);
        notice.setText(R.string.wake_unlock_prompt);
        setContentView(notice);
        handler.postDelayed(this::finish, deadline - now);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putLong(EXPIRES, deadline);
        super.onSaveInstanceState(state);
    }

    // Handler delays pause during deep sleep. Never use a late unlock as a fresh request.
    static boolean isFresh(long now, long deadline) {
        return deadline > now && deadline - now <= WINDOW_MS;
    }

    private static boolean stillAllowed(android.content.Context context) {
        return WakeService.enabled() && WakeService.requested(context)
                && WakeService.screenOffEnabled(context) && WakeService.hasAccess(context);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused || isFinishing() || !holdingWake) return;
        if (!isFresh(SystemClock.elapsedRealtime(), deadline)
                || !stillAllowed(this)) {
            finish();
            return;
        }
        var keyguard = getSystemService(KeyguardManager.class);
        if (!keyguard.isKeyguardLocked()) {
            continueAfterUnlock();
        } else if (!requestedUnlock) {
            requestedUnlock = true;
            keyguard.requestDismissKeyguard(this, new KeyguardManager.KeyguardDismissCallback() {
                @Override public void onDismissSucceeded() { continueAfterUnlock(); }
                @Override public void onDismissCancelled() { finish(); }
                @Override public void onDismissError() { finish(); }
            });
        }
    }

    private void continueAfterUnlock() {
        if (isFinishing() || isDestroyed()) return;
        var context = getApplicationContext();
        finish();
        new Handler(Looper.getMainLooper()).postDelayed(() -> {
            if (isFresh(SystemClock.elapsedRealtime(), deadline)
                    && stillAllowed(context)
                    && WakeService.canHearCommand(context)) {
                TikTokService.showWakePanel();
            }
        }, 300);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (holdingWake) WakeService.resumeWake();
        super.onDestroy();
    }
}

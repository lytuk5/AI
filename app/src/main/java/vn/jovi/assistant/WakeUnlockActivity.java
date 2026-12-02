package vn.jovi.assistant;

import android.app.Activity;
import android.app.KeyguardManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.widget.TextView;

public final class WakeUnlockActivity extends Activity {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean requestedUnlock;
    private boolean holdingWake;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!WakeService.enabled() || !WakeService.screenOffEnabled(this)) {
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
        handler.postDelayed(this::finish, 30000);
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (!focused || isFinishing() || !holdingWake) return;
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
            if (WakeService.enabled() && WakeService.screenOffEnabled(context)
                    && !context.getSystemService(KeyguardManager.class).isKeyguardLocked()) {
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

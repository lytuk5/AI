package vn.jovi.assistant;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.pm.PackageManager;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.os.PowerManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.Toast;

import java.util.Arrays;
import java.lang.ref.WeakReference;
import java.util.function.Consumer;

public final class TikTokService extends AccessibilityService {
    static final String[] PACKAGES = {"com.zhiliaoapp.musically", "com.ss.android.ugc.trill"};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Object pendingCommand = new Object();
    private Button control;
    private VoiceInput voice;
    private WakePanel wakePanel;
    private int commandGeneration;
    private static WeakReference<TikTokService> active = new WeakReference<>(null);

    static boolean configured(android.content.Context context) {
        String enabled = android.provider.Settings.Secure.getString(context.getContentResolver(),
                android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled == null) return false;
        var ownService = new android.content.ComponentName(context, TikTokService.class);
        for (String service : enabled.split(":")) {
            if (ownService.equals(android.content.ComponentName.unflattenFromString(service))) return true;
        }
        return false;
    }

    static boolean showWakePanel() {
        TikTokService service = active.get();
        if (service == null || service.wakePanel == null) return false;
        service.voice.close();
        return service.wakePanel.show();
    }

    static void dismissWakePanel() {
        TikTokService service = active.get();
        if (service == null) return;
        service.cancelPendingCommand();
        if (service.wakePanel != null) service.wakePanel.close();
    }

    static boolean openLockscreenWake() {
        TikTokService service = active.get();
        if (service == null) return false;
        service.startActivity(new android.content.Intent(service, WakeUnlockActivity.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        return true;
    }

    @Override protected void onServiceConnected() {
        voice = new VoiceInput(this);
        wakePanel = new WakePanel(this, this::runVoiceCommand, this::activeWindowId, this::cancelPendingCommand);
        active = new WeakReference<>(this);
        scheduleWindowCheck();
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        scheduleWindowCheck();
    }

    private boolean isTikTok(AccessibilityNodeInfo root) {
        CharSequence name = root == null ? null : root.getPackageName();
        return name != null && Arrays.asList(PACKAGES).contains(name.toString());
    }

    private boolean isYouTube(AccessibilityNodeInfo root) {
        CharSequence name = root == null ? null : root.getPackageName();
        return name != null && YouTubeSearch.PACKAGE.contentEquals(name);
    }

    private boolean isSupported(AccessibilityNodeInfo root) {
        return isTikTok(root) || isYouTube(root);
    }

    private final Runnable windowCheck = () -> {
        if (wakePanel != null && !wakePanel.canShow()) wakePanel.close();
        if (isSupported(getRootInActiveWindow()) && getSystemService(PowerManager.class).isInteractive()
                && !getSystemService(android.app.KeyguardManager.class).isDeviceLocked()) {
            showControl();
        } else {
            if (voice != null) voice.close();
            removeControl();
        }
    };

    private void scheduleWindowCheck() {
        handler.removeCallbacks(windowCheck);
        handler.postDelayed(windowCheck, 180);
    }

    private void showControl() {
        if (control != null) return;
        Button button = new Button(this);
        button.setText(R.string.app_name);
        button.setOnClickListener(view -> listen());
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.END;
        try {
            getSystemService(WindowManager.class).addView(button, params);
            control = button;
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException error) {
            android.util.Log.w("Jovi", "Could not attach voice control", error);
        }
    }

    private void listen() {
        var root = getRootInActiveWindow();
        if (!isSupported(root)) return;
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            message(getString(R.string.permission_hint));
            return;
        }
        int windowId = root.getWindowId();
        dismissWakePanel();
        voice.listen(() -> message(getString(R.string.listening)),
                phrase -> runVoiceCommand(this, windowId, phrase, this::message, null), this::message);
    }

    private int activeWindowId() {
        var root = getRootInActiveWindow();
        return root == null ? -1 : root.getWindowId();
    }

    private void cancelPendingCommand() {
        commandGeneration++;
        handler.removeCallbacksAndMessages(pendingCommand);
    }

    private void runVoiceCommand(android.content.Context display, int windowId, String phrase,
                                 Consumer<String> feedback, Consumer<String> askQuestion) {
        if (!getSystemService(PowerManager.class).isInteractive()
                || getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()) return;
        String command = VoiceInput.command(phrase);
        if (ReaderActivity.isReading()) {
            if (ReaderActivity.isStopCommand(command) || CommandParser.isCancel(command)) {
                ReaderActivity.run(display, "stop reading", feedback);
            }
            return;
        }
        cancelPendingCommand();
        int generation = commandGeneration;
        if (CommandParser.isCancel(command)) {
            feedback.accept(display.getString(R.string.command_cancelled));
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        var sequence = YouTubeSearch.searchAndPlay(phrase);
        if (sequence != null) {
            if (YouTubeSearch.launch(display, sequence.query(), feedback)) {
                playSearchResult(display, sequence, generation, 16, feedback);
            }
            return;
        }
        CharSequence packageName = root == null ? null : root.getPackageName();
        if (packageName != null && sameWindow(windowId, root.getWindowId()) && AppPolicy.canControl(this, packageName.toString())) {
            if (isYouTube(root) && handleYouTube(display, root, phrase, generation, feedback)) return;
            if (isTikTok(root) && isNextVideo(command)) {
                nextVideo(display, feedback);
                return;
            }
            if (ScreenCommands.run(this, root, phrase, feedback)) return;
        } else if (ScreenCommands.handles(phrase)) {
            feedback.accept(display.getString(R.string.screen_unavailable));
            return;
        }
        if (ReaderActivity.run(display, phrase, feedback) || HealthCommands.run(display, phrase, feedback)
                || ClockCommands.run(display, phrase, feedback)) return;
        AppCommands.run(display, phrase, feedback, askQuestion);
    }

    static boolean sameWindow(int expected, int current) {
        return expected >= 0 && expected == current;
    }

    private void playSearchResult(android.content.Context display, YouTubeSearch.SearchAndPlay sequence,
                                  int generation, int remaining, Consumer<String> feedback) {
        handler.postDelayed(() -> {
            if (generation != commandGeneration
                    || getSystemService(android.app.KeyguardManager.class).isKeyguardLocked()
                    || !getSystemService(PowerManager.class).isInteractive()
                    || !AppPolicy.canControl(this, YouTubeSearch.PACKAGE)) return;
            var root = getRootInActiveWindow();
            if (isYouTube(root) && YouTubeControls.showsQuery(root, sequence.query())
                    && YouTubeControls.openResult(root, sequence.result())) {
                feedback.accept(display.getString(R.string.command_done));
            } else if (remaining > 1) {
                playSearchResult(display, sequence, generation, remaining - 1, feedback);
            } else {
                feedback.accept(display.getString(R.string.result_missing, sequence.result()));
            }
        }, pendingCommand, 500);
    }

    private static boolean isNextVideo(String command) {
        return switch (command) {
            case "next video", "swipe up", "video tiếp theo", "lướt lên", "lướt sang video tiếp theo",
                 "lướt qua video tiếp theo", "lướt lên video tiếp theo" -> true;
            default -> false;
        };
    }

    private boolean handleYouTube(android.content.Context display, AccessibilityNodeInfo root, String phrase, int generation,
                                  Consumer<String> feedback) {
        if (YouTubeSearch.handle(display, phrase, true, feedback)) return true;
        String command = VoiceInput.command(phrase);
        int result = YouTubeControls.resultNumber(command);
        if (result != 0) {
            feedback.accept(YouTubeControls.openResult(root, result) ? display.getString(R.string.command_done)
                    : display.getString(R.string.result_missing, result));
            return true;
        }
        switch (command) {
            case "pause", "pause video", "tạm dừng", "dừng video" -> playback(display, root, true, generation, feedback);
            case "resume", "resume playback", "phát tiếp", "tiếp tục phát" -> playback(display, root, false, generation, feedback);
            default -> { return false; }
        }
        return true;
    }

    private void playback(android.content.Context display, AccessibilityNodeInfo root, boolean pause,
                          int generation, Consumer<String> feedback) {
        if (YouTubeControls.playback(root, pause)) {
            feedback.accept(display.getString(R.string.command_done));
            return;
        }
        if (!YouTubeControls.revealPlayer(root)) {
            feedback.accept(display.getString(R.string.player_missing));
            return;
        }
        retryPlayback(display, root.getWindowId(), pause, generation, 4, feedback);
    }

    private void retryPlayback(android.content.Context display, int windowId, boolean pause, int generation, int remaining,
                               Consumer<String> feedback) {
        handler.postDelayed(() -> {
            if (generation != commandGeneration || !getSystemService(PowerManager.class).isInteractive()) return;
            AccessibilityNodeInfo current = getRootInActiveWindow();
            if (!isYouTube(current) || current.getWindowId() != windowId
                    || !AppPolicy.canControl(this, YouTubeSearch.PACKAGE)
                    || getSystemService(android.app.KeyguardManager.class).isDeviceLocked()) return;
            if (YouTubeControls.playback(current, pause)) feedback.accept(display.getString(R.string.command_done));
            else if (remaining > 1) retryPlayback(display, windowId, pause, generation, remaining - 1, feedback);
            else feedback.accept(display.getString(R.string.player_missing));
        }, pendingCommand, 200);
    }

    private void nextVideo(android.content.Context display, Consumer<String> feedback) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (!isTikTok(root) || !getSystemService(PowerManager.class).isInteractive()
                || getSystemService(android.app.KeyguardManager.class).isDeviceLocked()) {
            feedback.accept(display.getString(R.string.swipe_failed));
            return;
        }
        Rect bounds = new Rect();
        root.getBoundsInScreen(bounds);
        if (bounds.isEmpty()) {
            feedback.accept(display.getString(R.string.swipe_failed));
            return;
        }
        Path swipe = new Path();
        swipe.moveTo(bounds.exactCenterX(), bounds.top + bounds.height() * 0.77f);
        swipe.lineTo(bounds.exactCenterX(), bounds.top + bounds.height() * 0.26f);
        GestureDescription gesture = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(swipe, 0, 190)).build();
        var callback = new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription completed) {
                feedback.accept(display.getString(R.string.command_done));
            }
            @Override public void onCancelled(GestureDescription cancelled) {
                feedback.accept(display.getString(R.string.swipe_failed));
            }
        };
        if (!dispatchGesture(gesture, callback, handler)) feedback.accept(display.getString(R.string.swipe_failed));
    }

    private void message(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    private void removeControl() {
        if (control != null) {
            try {
                getSystemService(WindowManager.class).removeView(control);
            } catch (IllegalArgumentException error) {
                android.util.Log.w("Jovi", "Voice control already detached", error);
            }
            control = null;
        }
    }

    @Override public void onInterrupt() {
        if (wakePanel != null) wakePanel.close();
        handler.removeCallbacksAndMessages(null);
        if (voice != null) voice.close();
        removeControl();
    }

    @Override public void onDestroy() {
        onInterrupt();
        if (wakePanel != null) wakePanel.destroy();
        if (active.get() == this) {
            active.clear();
            stopService(new android.content.Intent(this, WakeService.class));
        }
        super.onDestroy();
    }
}

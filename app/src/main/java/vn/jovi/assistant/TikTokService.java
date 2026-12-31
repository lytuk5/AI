package vn.jovi.assistant;

import android.Manifest;
import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.pm.PackageManager;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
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
    private ScreenSafety.Window commandWindow;
    private ScreenPage commandPage;
    private ScreenSafety.Window readingWindow;
    // A readout may last longer than the original confirmation. Keep only the window identity.
    private final Runnable checkReadout = new Runnable() {
        @Override public void run() {
            if (readingWindow == null || wakePanel == null) return;
            var current = getRootInActiveWindow();
            if (!WakeService.canHearCommand(TikTokService.this) || current == null
                    || !ScreenSafety.sameWindow(readingWindow.id(), readingWindow.packageName(),
                        current.getWindowId(), java.util.Objects.toString(current.getPackageName(), null))
                    || !AppPolicy.canReadScreen(TikTokService.this, readingWindow.packageName())) {
                closeCommand();
                wakePanel.close();
                return;
            }
            handler.postDelayed(this, 700);
        }
    };
    private WakePanel wakePanel;
    private int commandGeneration;
    private boolean watchingScreen;
    private final BroadcastReceiver screenEvents = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            // Cancel any pending action even if a rapid unlock precedes its next timer.
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) onInterrupt();
            else scheduleWindowCheck();
        }
    };

    private boolean permitted() {
        return active.get() == this && WakeService.canHearCommand(this) && configured(this);
    }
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

    static boolean readyForSearch(android.content.Context context) {
        return PolicyConsent.accepted(context) && active.get() != null && configured(context) && AppPolicy.canControl(context, YouTubeSearch.PACKAGE);
    }

    // A confirmed search from the activity has an explicit destination. It never clicks in the source app.
    static void startSearch(MainActivity activity, String phrase, Consumer<String> feedback) {
        TikTokService service = active.get();
        if (service == null || !readyForSearch(activity)) {
            feedback.accept(activity.getString(R.string.action_youtube_help));
            return;
        }
        if (activity.isFinishing() || activity.isDestroyed() || !WakeService.canHearCommand(activity)) return;
        var sequence = YouTubeSearch.searchAndPlay(phrase);
        var root = ScreenPage.freshRoot(service);
        if (sequence == null || root == null || !activity.getPackageName().contentEquals(
                String.valueOf(root.getPackageName()))) {
            feedback.accept(activity.getString(R.string.screen_changed));
            return;
        }
        service.closeCommand();
        var origin = new ScreenSafety.Window(root.getWindowId(), activity.getPackageName(), SystemClock.elapsedRealtime());
        int generation = service.commandGeneration;
        if (YouTubeSearch.launch(activity, sequence.query(), feedback)) {
            service.playSearchResult(service, sequence, generation, 16, result -> {
                if (!activity.isDestroyed()) feedback.accept(result);
                if (!activity.hasWindowFocus()) service.message(result);
            }, origin, null);
        }
    }

    static boolean wakePanelConnected(android.content.Context context) {
        TikTokService service = active.get();
        // The overlay is created lazily on the first call after binding.
        return service != null && configured(context) && PolicyConsent.accepted(context);
    }

    static boolean showWakePanel() {
        TikTokService service = active.get();
        if (service == null || !service.permitted() || !service.preparePanel()) return false;
        return service.canShowPanelOn(service.getRootInActiveWindow()) && service.wakePanel.show();
    }

    private boolean canShowPanelOn(AccessibilityNodeInfo root) {
        return root != null && root.getPackageName() != null
                && AppPolicy.canShowAssistant(this, root.getPackageName().toString());
    }

    static boolean canShowAssistant() {
        TikTokService service = active.get();
        return service != null && service.permitted()
                && service.canShowPanelOn(service.getRootInActiveWindow());
    }

    static boolean samePanelWindow(int id) {
        TikTokService service = active.get();
        return service != null && service.permitted()
                && service.matchesCommandWindow(id, service.getRootInActiveWindow());
    }

    static void dismissWakePanel() {
        TikTokService service = active.get();
        if (service == null) return;
        service.closeCommand();
        if (service.wakePanel != null) service.wakePanel.close();
    }

    static boolean openLockscreenWake() {
        TikTokService service = active.get();
        if (service == null || !WakeUnlockActivity.stillAllowed(service)) return false;
        service.startActivity(WakeUnlockActivity.request(service));
        return true;
    }

    @Override protected void onServiceConnected() {
        if (wakePanel != null) wakePanel.destroy();
        wakePanel = null;
        active = new WeakReference<>(this);
        if (!watchingScreen) {
            var filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
            filter.addAction(Intent.ACTION_SCREEN_ON);
            filter.addAction(Intent.ACTION_USER_PRESENT);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenEvents, filter, Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(screenEvents, filter);
            watchingScreen = true;
        }
        scheduleWindowCheck();
    }

    // Android can reconnect an existing grant during an update, before any Activity opens.
    private boolean preparePanel() {
        if (!PolicyConsent.accepted(this)) return false;
        if (wakePanel == null) {
            wakePanel = new WakePanel(this, this::runVoiceCommand, this::activeWindowId, this::closeCommand);
        }
        return true;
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

    private boolean canShowControl(AccessibilityNodeInfo root) {
        return (isTikTok(root) || isYouTube(root))
                && permitted()
                && AppPolicy.canControl(this, root.getPackageName().toString());
    }

    private boolean stillControllable(AccessibilityNodeInfo expected, ScreenPage page) {
        var current = ScreenPage.freshRoot(this);
        return canShowControl(current) && page != null
                && ScreenSafety.sameWindow(expected.getWindowId(), expected.getPackageName().toString(),
                        current.getWindowId(), current.getPackageName().toString())
                && page.matches(ScreenPage.capture(current));
    }

    private final Runnable windowCheck = () -> {
        if (!permitted()) {
            onInterrupt();
            return;
        }
        var root = getRootInActiveWindow();
        if (wakePanel != null && (!wakePanel.canShow() || !canShowPanelOn(root))) wakePanel.close();
        if (commandWindow != null && !matchesCommandWindow(commandWindow.id(), root)) {
            // A confirmation captured in one app must not survive switching apps.
            if (wakePanel != null) wakePanel.close();
            forgetPage();
        }
        if (canShowControl(root)) {
            showControl();
        } else {
            removeControl();
        }
    };

    private void scheduleWindowCheck() {
        handler.removeCallbacks(windowCheck);
        if (!permitted()) {
            if (control != null || commandWindow != null || readingWindow != null) onInterrupt();
            return;
        }
        handler.postDelayed(windowCheck, 180);
    }

    private void showControl() {
        if (control != null) return;
        Button button = new Button(this);
        button.setFilterTouchesWhenObscured(true);
        button.setText(R.string.app_name);
        button.setOnClickListener(view -> openPanelFromControl());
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

    private void openPanelFromControl() {
        var root = getRootInActiveWindow();
        if (!canShowControl(root)) {
            removeControl();
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            message(getString(R.string.permission_hint));
            return;
        }
        // Voice controls and the wake word share the same confirmation and cancellation flow.
        if (!showWakePanel()) message(getString(R.string.screen_unavailable));
    }

    private int activeWindowId() {
        forgetPage();
        var root = ScreenPage.freshRoot(this);
        if (!canShowPanelOn(root)) return -1;
        String pkg = root.getPackageName().toString();
        commandWindow = new ScreenSafety.Window(root.getWindowId(), pkg, SystemClock.elapsedRealtime());
        if (AppPolicy.canControl(this, pkg) || AppPolicy.canReadScreen(this, pkg)) commandPage = ScreenPage.capture(root);
        return commandWindow.id();
    }

    private void forgetPage() {
        commandWindow = null;
        commandPage = null;
    }

    private void closeCommand() {
        readingWindow = null;
        handler.removeCallbacks(checkReadout);
        cancelPendingCommand();
        forgetPage();
    }

    private boolean matchesCommandWindow(int id, AccessibilityNodeInfo root) {
        return root != null && root.getPackageName() != null && commandWindow != null
                && commandWindow.matches(id, root.getWindowId(), root.getPackageName().toString(),
                        SystemClock.elapsedRealtime());
    }

    private void cancelPendingCommand() {
        commandGeneration++;
        handler.removeCallbacksAndMessages(pendingCommand);
    }

    private void runVoiceCommand(android.content.Context display, int windowId, String phrase,
                                 Consumer<String> feedback, Consumer<String> askQuestion) {
        var expected = commandPage;
        var origin = commandWindow;
        closeCommand(); // Consume even an interrupted, locked or cancelled attempt.
        if (!permitted()) return;
        String command = VoiceInput.command(phrase);
        if (ReaderActivity.isReading()) {
            if (ReaderActivity.isStopCommand(command) || CommandParser.isCancel(command)) {
                ReaderActivity.run(display, "stop reading", feedback);
            }
            return;
        }
        int generation = commandGeneration;
        if (CommandParser.isCancel(command)) {
            feedback.accept(display.getString(R.string.command_cancelled));
            return;
        }
        AccessibilityNodeInfo root = ScreenPage.freshRoot(this);
        boolean sameWindow = origin != null && root != null && root.getPackageName() != null
                && origin.matches(windowId, root.getWindowId(), root.getPackageName().toString(),
                        SystemClock.elapsedRealtime());
        var sequence = YouTubeSearch.searchAndPlay(phrase);
        if (sequence != null) {
            // An intentional app launch may start from Jovi or Home, which are not controllable.
            if (!sameWindow || !canShowPanelOn(root)
                    || (AppPolicy.canControl(this, origin.packageName())
                        && (expected == null || !expected.matches(ScreenPage.capture(root))))) {
                feedback.accept(display.getString(R.string.screen_changed));
            } else if (YouTubeSearch.launch(display, sequence.query(), feedback)) {
                playSearchResult(display, sequence, generation, 16, feedback, origin, null);
            }
            return;
        }
        ScreenInput screen = ScreenInput.parse(phrase);
        boolean onScreen = screen != null;
        boolean readOnly = onScreen && screen.readOnly();
        boolean videoControl = YouTubeControls.resultNumber(command) != 0 || switch (command) {
            case "pause", "pause video", "tạm dừng", "dừng video", "resume", "resume playback", "phát tiếp",
                    "tiếp tục phát" -> true;
            default -> false;
        };
        if (sameWindow && (readOnly ? AppPolicy.canReadScreen(this, origin.packageName())
                : AppPolicy.canControl(this, origin.packageName()))
                && (onScreen || (isYouTube(root) && (videoControl || isSearch(command)))
                    || (isTikTok(root) && isNextVideo(command)))) {
            if (expected == null || !expected.matches(ScreenPage.capture(root))) {
                feedback.accept(display.getString(R.string.screen_changed));
                return;
            }
            if (!readOnly && isYouTube(root) && handleYouTube(display, root, phrase, generation, feedback, expected)) return;
            if (isTikTok(root) && isNextVideo(command)) {
                nextVideo(display, root, feedback, expected);
                return;
            }
            if (readOnly) {
                readingWindow = origin;
                handler.postDelayed(checkReadout, 700);
            }
            if (ScreenCommands.run(this, root, phrase, feedback, expected)) return;
        } else if (onScreen || videoControl || isNextVideo(command)) {
            feedback.accept(display.getString(readOnly ? (sameWindow
                    ? R.string.screen_read_permission : R.string.screen_changed) : R.string.screen_unavailable));
            return;
        }
        if (ReaderActivity.run(display, phrase, feedback) || HealthCommands.run(display, phrase, feedback)
                || ClockCommands.run(display, phrase, feedback)) return;
        AppCommands.run(display, phrase, feedback, askQuestion);
    }

    private void playSearchResult(android.content.Context display, YouTubeSearch.SearchAndPlay sequence,
                                  int generation, int remaining, Consumer<String> feedback,
                                  ScreenSafety.Window origin, ScreenPage results) {
        handler.postDelayed(() -> {
            if (generation != commandGeneration || !permitted()) return;
            var root = ScreenPage.freshRoot(this);
            boolean inSource = root != null && root.getPackageName() != null
                    && origin.matches(origin.id(), root.getWindowId(), root.getPackageName().toString(),
                            SystemClock.elapsedRealtime());
            if (!AppPolicy.canControl(this, YouTubeSearch.PACKAGE)
                    || SystemClock.elapsedRealtime() - origin.startedAt() >= 60_000L
                    || (root != null && !isYouTube(root) && !inSource)) {
                feedback.accept(display.getString(R.string.screen_changed));
                return;
            }
            boolean showing = isYouTube(root) && YouTubeControls.showsQuery(root, sequence.query());
            if (results != null) {
                // Require the same destination after the search settles. Never retry a click.
                if (!showing || !results.matches(ScreenPage.capture(root))) {
                    feedback.accept(display.getString(R.string.screen_changed));
                } else {
                    openVideo(display, root, sequence.result(), generation, feedback, results);
                }
                return;
            }
            ScreenPage candidate = showing ? ScreenPage.capture(root, sequence.result()) : null;
            if (remaining > 1) {
                playSearchResult(display, sequence, generation, remaining - 1, feedback, origin, candidate);
            } else {
                feedback.accept(display.getString(R.string.result_missing, sequence.result()));
            }
        }, pendingCommand, 500);
    }

    private void openVideo(android.content.Context display, AccessibilityNodeInfo root, int number, int generation,
                           Consumer<String> feedback, ScreenPage expected) {
        var selection = YouTubeControls.select(root, number);
        if (selection == null) {
            feedback.accept(display.getString(R.string.result_missing, number));
        } else if (generation != commandGeneration || !stillControllable(root, expected) || !selection.open()) {
            feedback.accept(display.getString(R.string.screen_changed));
        } else {
            checkPlayback(display, generation, selection.title(), 8, feedback);
        }
    }

    // Observe only. Retrying a click here could open another video or toggle playback again.
    private void checkPlayback(android.content.Context display, int generation, String expected, int remaining,
                               Consumer<String> feedback) {
        handler.postDelayed(() -> {
            if (generation != commandGeneration || !permitted()) return;
            var current = ScreenPage.freshRoot(this);
            if (!isYouTube(current) || !AppPolicy.canControl(this, YouTubeSearch.PACKAGE)) {
                feedback.accept(display.getString(R.string.video_requested));
            } else if (YouTubeControls.playing(current, expected)) {
                feedback.accept(display.getString(R.string.video_verified));
            } else if (remaining > 1) {
                checkPlayback(display, generation, expected, remaining - 1, feedback);
            } else {
                feedback.accept(display.getString(R.string.video_requested));
            }
        }, pendingCommand, 450);
    }

    private static boolean isNextVideo(String command) {
        String folded = CommandParser.foldAccents(command);
        if (folded.equals("vuot len") || folded.equals("vuot len tren")) return true;
        return switch (command) {
            case "next video", "swipe up", "video tiếp theo", "lướt lên", "lướt sang video tiếp theo",
                 "lướt qua video tiếp theo", "lướt lên video tiếp theo" -> true;
            default -> false;
        };
    }

    private static boolean isSearch(String command) {
        return command.equals("tìm") || command.startsWith("tìm ") || command.equals("search")
                || command.startsWith("search ") || command.equals("find") || command.startsWith("find ")
                || command.startsWith("open youtube") || command.startsWith("mở youtube");
    }

    private boolean handleYouTube(android.content.Context display, AccessibilityNodeInfo root, String phrase, int generation,
                                  Consumer<String> feedback, ScreenPage expected) {
        if (YouTubeSearch.handle(display, phrase, true, feedback)) return true;
        String command = VoiceInput.command(phrase);
        int result = YouTubeControls.resultNumber(command);
        if (result != 0) {
            openVideo(display, root, result, generation, feedback, expected);
            return true;
        }
        switch (command) {
            case "pause", "pause video", "tạm dừng", "dừng video" -> playback(display, root, true, generation, feedback, expected);
            case "resume", "resume playback", "phát tiếp", "tiếp tục phát" -> playback(display, root, false, generation, feedback, expected);
            default -> { return false; }
        }
        return true;
    }

    private void playback(android.content.Context display, AccessibilityNodeInfo root, boolean pause,
                          int generation, Consumer<String> feedback, ScreenPage expected) {
        if (!stillControllable(root, expected)) {
            feedback.accept(display.getString(R.string.screen_changed));
            return;
        }
        if (YouTubeControls.playback(root, pause)) {
            feedback.accept(display.getString(R.string.command_done));
            return;
        }
        if (!stillControllable(root, expected) || !YouTubeControls.revealPlayer(root)) {
            feedback.accept(display.getString(R.string.player_missing));
            return;
        }
        retryPlayback(display, root.getWindowId(), pause, generation, 4, feedback, expected);
    }

    private void retryPlayback(android.content.Context display, int windowId, boolean pause, int generation, int remaining,
                               Consumer<String> feedback, ScreenPage expected) {
        handler.postDelayed(() -> {
            if (generation != commandGeneration || !permitted()) return;
            AccessibilityNodeInfo current = ScreenPage.freshRoot(this);
            if (!isYouTube(current) || current.getWindowId() != windowId
                    || !AppPolicy.canControl(this, YouTubeSearch.PACKAGE)
                    || !expected.samePlayer(ScreenPage.capture(current))) {
                feedback.accept(display.getString(R.string.screen_changed));
                return;
            }
            if (YouTubeControls.playback(current, pause)) feedback.accept(display.getString(R.string.command_done));
            else if (remaining > 1) retryPlayback(display, windowId, pause, generation, remaining - 1, feedback, expected);
            else feedback.accept(display.getString(R.string.player_missing));
        }, pendingCommand, 200);
    }

    private void nextVideo(android.content.Context display, AccessibilityNodeInfo root, Consumer<String> feedback,
                           ScreenPage expected) {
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
        if (!stillControllable(root, expected) || !dispatchGesture(gesture, callback, handler)) {
            feedback.accept(display.getString(R.string.swipe_failed));
        }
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
        closeCommand();
        removeControl();
    }

    @Override public void onDestroy() {
        onInterrupt();
        if (watchingScreen) unregisterReceiver(screenEvents);
        if (wakePanel != null) wakePanel.destroy();
        // Wake listening has independent consent and a notification fallback.
        if (active.get() == this) active.clear();
        super.onDestroy();
    }
}

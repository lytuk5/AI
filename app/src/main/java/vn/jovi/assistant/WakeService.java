package vn.jovi.assistant;

import android.Manifest;
import android.app.*;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.os.*;
import android.util.Log;

import org.vosk.Model;

public final class WakeService extends Service {
    private static final String CHANNEL = "jovi_wake";
    private static final int ID = 18;
    static final String ACTION_COMMAND = "vn.jovi.assistant.WAKE_COMMAND";
    private static final String EXTRA_TOKEN = "wake_request_token";
    static final String RESPONSE_CHANNEL = "jovi_wake_response";
    private static final int RESPONSE_ID = 20;
    private final WakeRequest request = new WakeRequest();
    private static final int SAMPLE_RATE = WakeAudio.RATE;
    private static final int ACCESS_CHECK_MS = 5000;
    private static final String STOP = "vn.jovi.assistant.STOP_WAKE";
    private static final String RETRY = "vn.jovi.assistant.RETRY_WAKE";
    private static final String REQUESTED = "requested";
    private static final String SCREEN_OFF = "screen_off_wake";
    private volatile WakeAlias activeAlias;
    private static volatile WakeService current;
    private static volatile int commandSessions;
    // Distinguish audio recorded before a short intervening command from a new wake-up.
    private static volatile long commandGeneration;
    private static volatile boolean offlineWorker;
    private static final java.util.concurrent.atomic.AtomicBoolean capturing = new java.util.concurrent.atomic.AtomicBoolean();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Object standby = new Object();
    private volatile boolean running;
    private volatile Thread listener;
    // Only set on the UI thread, during synchronous creation of the first wake panel.
    private MicHandoff openingPanel;
    // An intervening lock, opt-out or configuration change invalidates every
    // buffered question even if the phone has already been unlocked again.
    private volatile long captureBoundary;

    static boolean openingQuestion() {
        WakeService service = current;
        return service != null && service.running && service.openingPanel != null
                && service.openingPanel.isQuestion();
    }

    static short[] takePanelQuestion() {
        WakeService service = current;
        if (service == null || !service.running || service.openingPanel == null
                || commandSessions != 1 || offlineWorker || !service.authorized()
                || !WakeQuery.enabled(service)) return null;
        return service.openingPanel.takeQuestion();
    }

    static VoiceRecorder takePanelMicrophone() {
        WakeService service = current;
        if (service == null || !service.running || service.openingPanel == null
                || commandSessions != 1 || offlineWorker || !service.authorized()
                || !canHearCommand(service)) return null;
        return service.openingPanel.take();
    }
    private volatile BackgroundWake.Input input = BackgroundWake.Input.PREPARING;
    private volatile boolean muted;
    private volatile boolean callActive;

    private boolean privacyBlocked() { return muted || callActive; }

    private final WakeInterruptions interruptions = new WakeInterruptions(this::checkInput);
    private int displayedStatus;
    private final Runnable updateNotice = this::refreshNotification;
    private volatile long pausedUntil;
    private volatile boolean listenWithScreenOff;
    private volatile boolean savePower;
    private SharedPreferences preferences;
    private PowerManager.WakeLock cpuLock;
    private boolean screenReceiverRegistered;
    private final BroadcastReceiver screenChange = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (!running) return;
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                commandGeneration++;
                clearResponse();
                captureBoundary++;
            } else if (Intent.ACTION_USER_PRESENT.equals(intent.getAction())) {
                captureBoundary++;
            }
            if (!authorized()) stopListening();
            else {
                refreshPrivacy();
                updateCpuLock();
                signalListener();
                scheduleNotification();
            }
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsChanged = (prefs, key) -> {
        captureBoundary++;
        signalListener();
        if (running && !requested(this)) stopListening();
        else if (WakeAlias.KEY.equals(key) || prefs == speechSettings()) refreshAlias();
        else if (SCREEN_OFF.equals(key)) refreshScreenOffMode();
    };
    private final Runnable checkAccess = new Runnable() {
        @Override public void run() {
            if (!running) return;
            if (!authorized()) stopListening();
            else {
                refreshAlias();
                refreshPrivacy();
                refreshNotification();
                handler.postDelayed(this, ACCESS_CHECK_MS);
            }
        }
    };

    // Android 10 and 11 lack audio mode callbacks. Keep a lightweight fallback
    // on those devices and if the audio server declined callback registration.
    private final Runnable checkMode = new Runnable() {
        @Override public void run() {
            if (!running || current != WakeService.this) return;
            if (refreshPrivacy()) scheduleNotification();
            handler.postDelayed(this, 1000);
        }
    };

    static boolean enabled() {
        WakeService service = current;
        return service != null && service.running;
    }

    // Starting the service does not mean that the wake recorder has started.
    static int homeStatus(Context context) {
        WakeService service = current;
        if (service == null || !service.running) return R.string.wake_paused;
        int status = service.notificationStatus();
        if (status != R.string.wake_waiting && status != R.string.wake_screen_off_notification) return status;
        boolean ready = capturing.get() && service.pausedUntil <= SystemClock.elapsedRealtime();
        boolean panel = TikTokService.wakePanelConnected(context);
        // The response channel does not exist until the first wake.
        NotificationChannel response = context.getSystemService(NotificationManager.class)
                .getNotificationChannel(RESPONSE_CHANNEL);
        return readyStatus(ready, panel, response != null
                && response.getImportance() == NotificationManager.IMPORTANCE_NONE);
    }

    static int readyStatus(boolean ready, boolean panel, boolean blocked) {
        if (!ready) return R.string.wake_service_preparing;
        if (panel) return R.string.wake_panel_ready;
        return blocked ? R.string.wake_response_blocked : R.string.wake_notification_ready;
    }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE);
    }

    private SharedPreferences speechSettings() { return getSharedPreferences("speech_pack", MODE_PRIVATE); }

    static boolean requested(Context context) { return settings(context).getBoolean(REQUESTED, false); }

    static boolean notificationsAllowed(Context context) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        NotificationChannel channel = manager.getNotificationChannel(CHANNEL);
        return manager.areNotificationsEnabled()
                && (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                        == PackageManager.PERMISSION_GRANTED)
                && (channel == null || channel.getImportance() != NotificationManager.IMPORTANCE_NONE);
    }

    static boolean hasAccess(Context context) {
        return context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                && notificationsAllowed(context);
    }

    static boolean packsAvailable(Context context) {
        if (!BuildConfig.MINI) return true;
        return VoicePack.selected(context).available(context) && WakeAlias.current(context).pack().available(context);
    }

    private boolean authorized() {
        return PolicyConsent.accepted(this) && requested(this) && hasAccess(this);
    }

    static void createChannel(Context context) {
        context.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                CHANNEL, context.getString(R.string.wake_title), NotificationManager.IMPORTANCE_LOW));
    }

    static PendingIntent openApp(Context context) {
        return PendingIntent.getActivity(context, 0, new Intent(context, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE);
    }

    // With no permitted overlay, Android requires a user action to bring an Activity forward.
    // The exported Activity must not accept the action string alone as permission to record.
    static boolean consumeCommand(Intent intent) {
        WakeService service = current;
        if (service == null || intent == null || !ACTION_COMMAND.equals(intent.getAction())
                || !service.request.consume(intent.getStringExtra(EXTRA_TOKEN),
                        SystemClock.elapsedRealtime(), commandGeneration)) return false;
        service.clearResponse();
        return service.running && !service.privacyBlocked() && service.authorized() && canHearCommand(service)
                && commandSessions == 0;
    }

    private void clearResponse() {
        request.clear();
        getSystemService(NotificationManager.class).cancel(RESPONSE_ID);
    }

    static void offerCommand() {
        WakeService service = current;
        if (service == null || !service.running || service.privacyBlocked() || !service.authorized() || commandSessions != 0
                || (!canHearCommand(service) && !service.listenWithScreenOff)) return;
        service.notifyCommand();
    }

    private void notifyCommand() {
        NotificationManager manager = getSystemService(NotificationManager.class);
        try {
            manager.createNotificationChannel(new NotificationChannel(RESPONSE_CHANNEL,
                    getString(R.string.wake_request_channel), NotificationManager.IMPORTANCE_HIGH));
            // Never bypass a muted response channel. The visible service notification
            // remains available to return to the app.
            NotificationChannel channel = manager.getNotificationChannel(RESPONSE_CHANNEL);
            if (channel == null || channel.getImportance() == NotificationManager.IMPORTANCE_NONE) return;
            var intent = new Intent(this, MainActivity.class).setAction(ACTION_COMMAND)
                    .putExtra(EXTRA_TOKEN, request.issue(SystemClock.elapsedRealtime(), commandGeneration))
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            PendingIntent tap = PendingIntent.getActivity(this, RESPONSE_ID, intent,
                    PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_CANCEL_CURRENT | PendingIntent.FLAG_ONE_SHOT);
            String text = getString(R.string.wake_request_text);
            manager.notify(RESPONSE_ID, new Notification.Builder(this, RESPONSE_CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .setContentTitle(getString(R.string.wake_request_title))
                    .setContentText(text).setStyle(new Notification.BigTextStyle().bigText(text))
                    .setContentIntent(tap).setTimeoutAfter(WakeRequest.LIFETIME_MS)
                    .setAutoCancel(true).build());
        } catch (SecurityException revoked) {
            request.clear();
            if (!authorized()) stopListening();
        }
    }

    private void refreshAlias() {
        WakeAlias next = WakeAlias.current(this);
        if (next.sameAs(activeAlias)) return;
        if (running && !packsAvailable(this)) {
            stopListening();
            return;
        }
        if (running) input = BackgroundWake.Input.PREPARING;
        activeAlias = next;
        clearResponse();
        if (running) scheduleNotification();
        signalListener();
    }

    static boolean screenOffEnabled(Context context) { return settings(context).getBoolean(SCREEN_OFF, false); }

    static void setScreenOffEnabled(Context context, boolean enabled) {
        settings(context).edit().putBoolean(SCREEN_OFF, enabled).apply();
    }

    static boolean mayListen(boolean interactive, boolean locked, boolean screenOffEnabled) {
        return screenOffEnabled || (interactive && !locked);
    }

    // Screen-off consent covers the local wake phrase only, never a spoken command.
    static boolean canHearCommand(Context context) {
        WakeService service = current;
        return (service == null || !service.running || !service.privacyBlocked()) && canUseText(context);
    }

    // A call or a muted input blocks speech, but should never discard a typed draft.
    static boolean canUseText(Context context) {
        if (!PolicyConsent.accepted(context)) return false;
        PowerManager power = context.getSystemService(PowerManager.class);
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        return mayListen(power.isInteractive(), keyguard.isKeyguardLocked() || keyguard.isDeviceLocked(), false);
    }

    static void pauseForCommand() {
        commandGeneration++;
        commandSessions++;
        WakeService service = current;
        if (service != null) {
            service.signalListener();
            service.scheduleNotification();
        }
    }

    static long turn() { return commandGeneration; }

    static boolean claimUnlock(long issued, long expectedTurn, boolean restored) {
        WakeService service = current;
        if (service == null || !service.running || service.privacyBlocked() || !WakeUnlockActivity.stillAllowed(service)
                || !BackgroundWake.freshLaunch(SystemClock.elapsedRealtime(), issued, expectedTurn,
                        commandGeneration, commandSessions, restored)) return false;
        pauseForCommand();
        return true;
    }

    static void afterUnlock(long expectedTurn, long deadline) {
        WakeService service = current;
        long until = BackgroundWake.unlockHoldUntil(SystemClock.elapsedRealtime(), deadline,
                expectedTurn, commandGeneration);
        resumeWake(until);
        if (until == 0 || service == null || !service.running) return;
        // Both keyguard and the active accessibility window can lag dismissal.
        // Re-check eligibility before showing anything, never retry an opened panel.
        service.handler.postDelayed(new Runnable() {
            private int attempts;
            @Override public void run() {
                long now = SystemClock.elapsedRealtime();
                if (service != current || service.privacyBlocked() || expectedTurn != commandGeneration
                        || commandSessions != 0 || !WakeUnlockActivity.stillAllowed(service)
                        || !WakeUnlockActivity.isFresh(now, deadline)) return;
                if (now >= until || service.pausedUntil != until) {
                    offerCommand();
                    return;
                }
                try {
                    boolean ready = canHearCommand(service) && TikTokService.canShowAssistant();
                    if (!ready && BackgroundWake.retryUnlock(now, until, ++attempts)) {
                        service.handler.postDelayed(this, BackgroundWake.UNLOCK_RECHECK_MS);
                        return;
                    }
                    if (!ready || !TikTokService.showWakePanel()) offerCommand();
                } catch (RuntimeException unavailable) {
                    offerCommand();
                }
            }
        }, BackgroundWake.UNLOCK_SETTLE_MS);
    }

    static void resumeWake() { resumeWake(0); }

    private static void resumeWake(long until) {
        WakeService service = current;
        if (commandSessions > 0 && --commandSessions == 0 && service != null) {
            service.pausedUntil = until;
            service.signalListener();
            service.scheduleNotification();
        }
    }

    private void signalListener() {
        synchronized (standby) { standby.notifyAll(); }
    }

    // A screen/unlock broadcast or command completion normally ends the wait immediately.
    // Keep a bounded fallback for devices that omit USER_PRESENT.
    private void awaitListening() throws InterruptedException {
        synchronized (standby) {
            while (listening()) {
                long delay = standbyDelay(offlineWorker || privacyBlocked() || (!listenWithScreenOff && !canHearCommand(this)),
                        commandSessions, pausedUntil - SystemClock.elapsedRealtime());
                if (delay == 0) return;
                standby.wait(delay);
            }
        }
    }

    static long standbyDelay(boolean screenBlocked, int sessions, long remainingPause) {
        if (screenBlocked || sessions > 0) return ACCESS_CHECK_MS;
        return Math.max(0L, Math.min(ACCESS_CHECK_MS, remainingPause));
    }

    static boolean offlineInUse() { return offlineWorker; }

    static void setOfflineWorker(boolean active) {
        offlineWorker = active;
        WakeService service = current;
        if (service != null) {
            service.signalListener();
            service.scheduleNotification();
        }
    }

    static void whenMicrophoneReleased(Handler handler, java.util.function.BooleanSupplier active,
                                       Runnable ready, Runnable busy) {
        long deadline = SystemClock.elapsedRealtime() + 2000;
        Runnable check = new Runnable() {
            @Override public void run() {
                if (!active.getAsBoolean()) return;
                if (!offlineWorker && !capturing.get()) ready.run();
                else if (SystemClock.elapsedRealtime() >= deadline) busy.run();
                else handler.postDelayed(this, 25);
            }
        };
        check.run();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate();
        preferences = settings(this);
        preferences.registerOnSharedPreferenceChangeListener(settingsChanged);
        speechSettings().registerOnSharedPreferenceChangeListener(settingsChanged);
    }

    // An earlier thread can still be decoding when Android restarts this service instance.
    private boolean listening() {
        return running && listener == Thread.currentThread();
    }

    private void haltListener() {
        if (running && current == this) commandGeneration++;
        running = false;
        if (current == this) {
            clearResponse();
            CommandDecoders.clear();
        }
        Thread old = listener;
        listener = null;
        if (old != null) old.interrupt(); // Includes a microphone retry wait of up to 15 s.
        handler.removeCallbacks(checkAccess);
        handler.removeCallbacks(checkMode);
        handler.removeCallbacks(updateNotice);
        if (screenReceiverRegistered) {
            interruptions.stop(getApplication());
            unregisterReceiver(screenChange);
            screenReceiverRegistered = false;
        }
        if (cpuLock != null && cpuLock.isHeld()) cpuLock.release();
    }

    private void stopListening() {
        haltListener();
        if (current == this) TikTokService.dismissWakePanel();
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && STOP.equals(intent.getAction())) {
            stopListening();
            preferences.edit().putBoolean(REQUESTED, false).putBoolean(SCREEN_OFF, false).apply();
            WakeBootReceiver.clear(this);
            return START_NOT_STICKY;
        }
        if (intent != null && RETRY.equals(intent.getAction()) && !running) {
            // A stale notification must never restart a stopped microphone.
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        // A null intent is a system restart. Never treat a restart as fresh consent.
        if (!authorized() || !packsAvailable(this)) {
            stopListening();
            return START_NOT_STICKY;
        }
        if (running) {
            checkInput(false);
            return START_STICKY;
        }
        AppAccess.watch(this);
        createChannel(this);
        PendingIntent open = openApp(this);
        cpuLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Jovi:Hotword");
        cpuLock.setReferenceCounted(false);
        listenWithScreenOff = screenOffEnabled(this);
        input = BackgroundWake.Input.PREPARING;
        AudioManager audioManager = getSystemService(AudioManager.class);
        muted = audioManager.isMicrophoneMute();
        callActive = BackgroundWake.callMode(audioManager.getMode());
        displayedStatus = notificationStatus();
        Notification notification = notification(open, displayedStatus);
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(ID, notification);
            }
        } catch (SecurityException | IllegalStateException denied) {
            // The initiating Activity may have gone into the background before Android starts us.
            Log.w("Jovi", "Microphone foreground service unavailable", denied);
            android.widget.Toast.makeText(this, R.string.wake_failed, android.widget.Toast.LENGTH_LONG).show();
            WakeBootReceiver.remind(this);
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        refreshAlias();
        pausedUntil = 0;
        running = true;
        current = this;
        WakeBootReceiver.clear(this);
        handler.postDelayed(checkAccess, ACCESS_CHECK_MS);
        var screens = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screens.addAction(Intent.ACTION_SCREEN_OFF);
        screens.addAction(Intent.ACTION_USER_PRESENT);
        screens.addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED);
        screens.addAction(AudioManager.ACTION_MICROPHONE_MUTE_CHANGED);
        screens.addAction(NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED);
        screens.addAction(NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenChange, screens, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenChange, screens);
        screenReceiverRegistered = true;
        interruptions.start(getApplication(), handler);
        if (!interruptions.hasModeCallback()) handler.postDelayed(checkMode, 1000);
        refreshPrivacy();
        updateCpuLock();
        listener = new Thread(this::listen, "Jovi wake word");
        listener.start();
        return START_STICKY;
    }

    // Main thread. The permission and lock checks in capture() still apply after every wakeup.
    private void checkInput(boolean sourceRemoved) {
        if (!running || current != this) return;
        if (!authorized()) {
            stopListening();
            return;
        }
        if (!refreshPrivacy() && BackgroundWake.reopen(input, sourceRemoved)) captureBoundary++;
        signalListener();
        scheduleNotification();
    }

    private boolean refreshPrivacy() {
        AudioManager manager = getSystemService(AudioManager.class);
        boolean next = manager.isMicrophoneMute();
        boolean call = BackgroundWake.callMode(manager.getMode());
        if (next == muted && call == callActive) return false;
        muted = next;
        callActive = call;
        // Invalidate even a completed wake that is still in the UI queue.
        commandGeneration++;
        pausedUntil = 0;
        captureBoundary++;
        clearResponse();
        updateCpuLock();
        signalListener();
        return true;
    }

    private void updateInputStatus(BackgroundWake.Input next) {
        if (input == next || !listening()) return;
        input = next;
        if (BuildConfig.DEBUG) Log.d("JoviWake", "input=" + next);
        scheduleNotification();
    }

    private void scheduleNotification() {
        // Rapid recorder hand-offs should not flood Android with notifications.
        handler.removeCallbacks(updateNotice);
        handler.postDelayed(updateNotice, 180);
    }

    private int notificationStatus() {
        if (muted) return R.string.wake_service_muted;
        if (callActive) return R.string.wake_service_busy;
        if (!listenWithScreenOff && !canHearCommand(this)) return R.string.wake_service_locked;
        if (BackgroundWake.commandInProgress(commandSessions, offlineWorker)) return R.string.wake_service_command;
        return switch (input) {
            case PREPARING -> R.string.wake_service_preparing;
            case NO_SIGNAL -> R.string.wake_no_signal;
            case SILENCED -> R.string.wake_service_busy;
            case RETRYING -> R.string.wake_service_retry;
            case LISTENING -> listenWithScreenOff ? R.string.wake_screen_off_notification : R.string.wake_waiting;
        };
    }

    private void refreshNotification() {
        if (!running || current != this) return;
        // Runs for recorder state changes as well as periodic access checks,
        // even when the same notification is already displayed.
        updateCpuLock();
        int status = notificationStatus();
        if (status == displayedStatus) return;
        if (!authorized()) {
            stopListening();
            return;
        }
        try {
            getSystemService(NotificationManager.class).notify(ID, notification(openApp(this), status));
            displayedStatus = status;
        } catch (SecurityException revoked) {
            stopListening();
        }
    }

    private Notification notification(PendingIntent open, int statusId) {
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, WakeService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        String status = getString(statusId);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(status)
                .setStyle(new Notification.BigTextStyle().bigText(status))
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(open)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(
                        this, android.R.drawable.ic_media_pause), getString(R.string.wake_stop_action), stop).build());
        if (Build.VERSION.SDK_INT >= 31) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        }
        if (statusId == R.string.wake_service_retry || statusId == R.string.wake_no_signal) {
            PendingIntent retry = PendingIntent.getService(this, 2,
                    new Intent(this, WakeService.class).setAction(RETRY), PendingIntent.FLAG_IMMUTABLE);
            builder.addAction(new Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(
                    this, android.R.drawable.ic_btn_speak_now), getString(R.string.wake_service_retry_action), retry).build());
        }
        return builder.build();
    }

    private void refreshScreenOffMode() {
        if (!running || cpuLock == null) return;
        listenWithScreenOff = screenOffEnabled(this);
        if (!listenWithScreenOff) {
            commandGeneration++;
            clearResponse();
        }
        updateCpuLock();
        signalListener();
        refreshNotification();
    }

    // Only keep an opted-in screen-off listener awake while it can use the mic.
    @android.annotation.SuppressLint("WakelockTimeout")
    private void updateCpuLock() {
        if (!running || cpuLock == null) return;
        PowerManager power = getSystemService(PowerManager.class);
        boolean interactive = power.isInteractive();
        savePower = !interactive || power.isPowerSaveMode();
        boolean hold = BackgroundWake.holdCpu(listenWithScreenOff, interactive, privacyBlocked(),
                BackgroundWake.commandInProgress(commandSessions, offlineWorker), input);
        if (hold && !cpuLock.isHeld()) cpuLock.acquire();
        if (!hold && cpuLock.isHeld()) cpuLock.release();
    }

    private void listen() {
        Thread owner = Thread.currentThread();
        try {
            while (listening()) {
                awaitListening();
                if (!listening()) return;
                WakeAlias alias = activeAlias;
                VoicePack pack = alias.pack();
                // Let the command decoder warm up in parallel with the wake model.
                // No audio is read by this worker, and idle models expire on their own.
                if (listening() && canHearCommand(this)) CommandDecoders.prepare(this);
                var directory = SpeechModel.directory(this, pack.cache, pack.asset, pack.folder, this::listening);
                try (Model model = new Model(directory.getAbsolutePath())) {
                    capture(model, alias);
                }
            }

        } catch (Exception | LinkageError error) {
            if (listening()) {
                Log.e("Jovi", "Wake listener stopped: " + error.getClass().getSimpleName());
                handler.post(() -> {
                    if (!running || listener != owner) return;
                    android.widget.Toast.makeText(this, R.string.wake_failed, android.widget.Toast.LENGTH_LONG).show();
                    stopListening();
                    WakeBootReceiver.remind(this);
                });
            }
        }
    }

    private boolean stillCapturing(WakeAlias alias, long generation, long boundary) {
        return listening() && !privacyBlocked() && alias == activeAlias
                && !BackgroundWake.commandInProgress(commandSessions, offlineWorker)
                && commandGeneration == generation && captureBoundary == boundary
                && pausedUntil <= SystemClock.elapsedRealtime();
    }

    private void waitForRetry(int delay, WakeAlias alias, long generation, long boundary)
            throws InterruptedException {
        synchronized (standby) {
            if (stillCapturing(alias, generation, boundary)) standby.wait(delay);
        }
    }

    private boolean mediaActive() { return mediaActive(this); }

    static boolean mediaActive(Context context) {
        // Playback is a risk signal only. No app, track or speaker identification.
        try {
            return context.getSystemService(AudioManager.class).isMusicActive();
        } catch (SecurityException | IllegalStateException unavailable) {
            return true;
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private void capture(Model model, WakeAlias alias) throws Exception {
        short[] audio = new short[WakeAudio.MAX_READ];
        int retryDelay = BackgroundWake.FIRST_RETRY_MS;
        int bufferBytes = 0;
        Thread owner = Thread.currentThread();
        var stream = new WakeStream(SAMPLE_RATE, true);
        while (listening() && alias == activeAlias) {
            awaitListening();
            if (!listening() || alias != activeAlias) return;
            if (!authorized()) throw new SecurityException("Wake listening permission revoked");
            long generation = commandGeneration;
            long boundary = captureBoundary;
            if (bufferBytes == 0) {
                int size = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT);
                if (size == AudioRecord.ERROR_BAD_VALUE) throw new IllegalStateException("Unsupported wake microphone format");
                if (size <= 0) {
                    // The audio server may be restarting during a route change.
                    updateInputStatus(BackgroundWake.Input.RETRYING);
                    waitForRetry(retryDelay, alias, generation, boundary);
                    retryDelay = BackgroundWake.retryDelay(nextRetryDelay(retryDelay), false,
                            !stillCapturing(alias, generation, boundary));
                    continue;
                }
                // Up to two seconds of scheduling slack. Each read is at most 100 ms.
                bufferBytes = Math.max(size, 2 * SAMPLE_RATE * Short.BYTES);
            }
            boolean verifyCall = alias.pack() == VoicePack.VI && android.os.Process.is64Bit()
                    && canHearCommand(this);
            boolean questions = verifyCall && WakeQuery.enabled(this);
            boolean retryCapture;
            boolean streamRetry = false;
            VoiceRecorder mic = null;
            if (!capturing.compareAndSet(false, true)) {
                Thread.sleep(100);
                continue;
            }
            try (var gate = new WakeVoiceGate(SileroGuard.open(this));
                 var detector = new WakeDetector(model, alias, questions, this::mediaActive,
                    !verifyCall ? null : (pcm, length) -> CommandDecoders.verifyCall(this, pcm, length, alias,
                            () -> running && current == this && listener == owner && alias == activeAlias
                                    && commandGeneration == generation && captureBoundary == boundary
                                    && !privacyBlocked() && canHearCommand(this)
                                    && authorized() && !mediaActive()))) {
                if (!stillCapturing(alias, generation, boundary)
                        || (!listenWithScreenOff && !canHearCommand(this))) continue;
                // A device may temporarily reject one source during a call or
                // a Bluetooth route change. Retry on the alternate source.
                try {
                    mic = VoiceRecorder.Devices.acquire(stream.useSpeechSource(), bufferBytes);
                    if (!stillCapturing(alias, generation, boundary)
                            || ((!listenWithScreenOff || verifyCall) && !canHearCommand(this))) continue;
                    retryCapture = !startCapture(mic);
                } catch (IllegalStateException | IllegalArgumentException unavailable) {
                    retryCapture = true;
                }
                if (retryCapture) {
                    stream.failedCapture();
                    updateInputStatus(BackgroundWake.Input.RETRYING);
                }
                stream.newCapture();
                if (BuildConfig.DEBUG) Log.d("JoviWake", "captureStarted=" + !retryCapture);
                long lastRead = SystemClock.elapsedRealtime();
                long lastSilenceCheck = -1;
                boolean silenced = false;
                boolean checkUnlock = !verifyCall && listenWithScreenOff && alias.pack() == VoicePack.VI
                        && android.os.Process.is64Bit();
                while (!retryCapture && stillCapturing(alias, generation, boundary)) {
                    int count;
                    try {
                        count = mic.read(audio, 0, audio.length, AudioRecord.READ_NON_BLOCKING);
                    } catch (IllegalStateException disconnected) {
                        count = AudioRecord.ERROR_DEAD_OBJECT;
                    }
                    long now = SystemClock.elapsedRealtime();
                    if (BackgroundWake.lostStream(count, lastRead, now)) {
                        stream.failedCapture();
                        updateInputStatus(BackgroundWake.Input.RETRYING);
                        retryCapture = true;
                        break;
                    }
                    if (count == 0) {
                        waitForRetry(BackgroundWake.pollDelay(detector.inPhrase(), silenced, savePower),
                                alias, generation, boundary);
                        continue;
                    }
                    // Empty reads do not need keyguard IPC. Verify every actual
                    // packet before feeding even one sample to a wake decoder.
                    if (!stillCapturing(alias, generation, boundary)
                            || ((!listenWithScreenOff || verifyCall) && !canHearCommand(this))) break;
                    lastRead = now;
                    if (lastSilenceCheck < 0 || lastRead - lastSilenceCheck
                            >= BackgroundWake.silenceCheckDelay(detector.inPhrase(), silenced)) {
                        // Do not repurpose samples queued while the phone was locked.
                        if (checkUnlock && canHearCommand(this)) break;
                        boolean clientSilenced;
                        try {
                            clientSilenced = mic.silenced();
                        } catch (IllegalStateException disconnected) {
                            stream.failedCapture();
                            updateInputStatus(BackgroundWake.Input.RETRYING);
                            retryCapture = true;
                            break;
                        }
                        if (clientSilenced != silenced) {
                            // A fresh recorder discards delayed speech and native VAD state.
                            if (silenced) break;
                            detector.reset();
                            gate.close();
                            stream.newCapture();
                        }
                        silenced = clientSilenced;
                        lastSilenceCheck = lastRead;
                    }
                    var frame = stream.accept(audio, count, silenced);
                    updateInputStatus(BackgroundWake.input(silenced, stream.missingInput()));
                    if (frame == WakeStream.Frame.RETRY) {
                        if (BuildConfig.DEBUG) Log.d("JoviWake", "No input, retry. silenced=" + silenced);
                        retryCapture = true;
                        streamRetry = true;
                        break;
                    }
                    if (silenced || frame == WakeStream.Frame.SILENT) continue;
                    if (!stream.missingInput()) retryDelay = BackgroundWake.FIRST_RETRY_MS;
                    gate.process(audio, count);
                    MicHandoff handoff = detector.accept(audio, count, mic);
                    if (handoff == null) continue;
                    // Another recorder can take the microphone while the last
                    // packet is being decoded. Discard the whole interrupted turn.
                    try {
                        if (mic.silenced()) {
                            handoff.decline();
                            updateInputStatus(BackgroundWake.Input.SILENCED);
                            retryCapture = streamRetry = true;
                            break;
                        }
                    } catch (IllegalStateException disconnected) {
                        handoff.decline();
                        stream.failedCapture();
                        updateInputStatus(BackgroundWake.Input.RETRYING);
                        retryCapture = true;
                        break;
                    }
                    if (!stillCapturing(alias, generation, boundary)
                            || (handoff.isQuestion() && !WakeQuery.enabled(this))) {
                        handoff.decline();
                        break;
                    }
                    // Include native decoding time in the freshness budget.
                    // A stale phrase must not appear fresh after a CPU stall.
                    long detected = lastRead;
                    pausedUntil = detected + 16000;
                    // A completed question never needs a live recorder.
                    if (handoff.isQuestion()) {
                        VoiceRecorder completed = mic;
                        mic = null;
                        try {
                            completed.release();
                        } catch (RuntimeException failure) {
                            handoff.decline();
                            throw failure;
                        }
                    }
                    if (handler.post(() -> present(owner, detected, generation, boundary, alias, handoff))) {
                        if (handoff.awaitTaken(1100)) mic = null;
                    } else {
                        handoff.decline();
                        pausedUntil = 0;
                    }
                    break;
                }
            } finally {
                stream.clearHistory();
                java.util.Arrays.fill(audio, (short) 0);
                try {
                    if (mic != null) mic.release();
                } catch (IllegalStateException disconnected) {
                    // The audio service may have already torn down a dead input.
                    updateInputStatus(BackgroundWake.Input.RETRYING);
                    retryCapture = true;
                } finally {
                    if (input == BackgroundWake.Input.LISTENING) {
                        updateInputStatus(BackgroundWake.Input.PREPARING);
                    }
                    capturing.set(false);
                }
            }
            if (listening() && retryCapture) {
                if (!streamRetry) bufferBytes = 0;
                retryDelay = BackgroundWake.retryDelay(retryDelay, streamRetry, false);
                waitForRetry(retryDelay, alias, generation, boundary);
                retryDelay = BackgroundWake.retryDelay(nextRetryDelay(retryDelay), streamRetry,
                        !stillCapturing(alias, generation, boundary));
            }
        }
    }

    private void present(Thread owner, long detected, long generation, long boundary, WakeAlias alias, MicHandoff handoff) {
        try {
            if (!running || listener != owner) return;
            if (!authorized()) {
                stopListening();
                return;
            }
            if (refreshPrivacy()) scheduleNotification();
            if (privacyBlocked() || !currentDetection(detected, SystemClock.elapsedRealtime(), generation,
                    commandGeneration, commandSessions) || alias != activeAlias
                    || boundary != captureBoundary || !alias.sameAs(WakeAlias.current(this))
                    || (handoff.isQuestion() && (!WakeQuery.enabled(this) || !handoff.hasQuestion()))) {
                pausedUntil = 0;
                signalListener();
                return;
            }
            Log.i("Jovi", "Wake phrase detected");
            if (canHearCommand(this)) CommandDecoders.prepare(this);
            clearResponse();
            try {
                boolean unlocked = canHearCommand(this);
                if (unlocked) openingPanel = handoff;
                boolean shown = unlocked ? TikTokService.showWakePanel()
                        : listenWithScreenOff && TikTokService.openLockscreenWake();
                if (!shown || (unlocked && commandSessions == 0)) {
                    pausedUntil = detected + 1500;
                    offerCommand();
                } else if (!unlocked) {
                    // A background start can be denied without throwing. Only a
                    // real Activity claim increments commandGeneration.
                    long fallback = SystemClock.elapsedRealtime() + BackgroundWake.UNLOCK_LAUNCH_MS;
                    pausedUntil = fallback;
                    handler.postDelayed(() -> {
                        if (!running || listener != owner || pausedUntil != fallback || !listenWithScreenOff
                                || generation != commandGeneration || commandSessions != 0) return;
                        pausedUntil = 0;
                        signalListener();
                        offerCommand();
                    }, BackgroundWake.UNLOCK_LAUNCH_MS);
                }
            } catch (RuntimeException error) {
                Log.w("Jovi", "Could not show wake screen", error);
                pausedUntil = 0;
                offerCommand();
            } finally {
                openingPanel = null;
                signalListener();
            }
        } finally {
            handoff.decline();
        }
    }

    static boolean currentDetection(long detectedAt, long now, long started, long current, int sessions) {
        return sessions == 0 && started == current && detectedAt >= 0
                && now >= detectedAt && now - detectedAt < 3000;
    }

    static int nextRetryDelay(int delay) {
        return Math.min(Math.max(250, delay), 7500) * 2;
    }

    private static boolean startCapture(VoiceRecorder mic) {
        if (mic.getState() != AudioRecord.STATE_INITIALIZED) return false;
        try {
            mic.startRecording();
            return mic.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING;
        } catch (IllegalStateException temporarilyUnavailable) {
            return false;
        }
    }

    static boolean isWakePhrase(String value) {
        return WakeAlias.isDefault(value);
    }

    @Override public void onDestroy() {
        haltListener();
        AppAccess.unwatch(this);
        if (preferences != null) preferences.unregisterOnSharedPreferenceChangeListener(settingsChanged);
        speechSettings().unregisterOnSharedPreferenceChangeListener(settingsChanged);
        if (current == this) {
            current = null;
            TikTokService.dismissWakePanel();
        }
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}

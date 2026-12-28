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
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.*;
import android.util.Log;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

public final class WakeService extends Service {
    private static final String CHANNEL = "jovi_wake";
    private static final int ID = 18;
    private static final int SAMPLE_RATE = 16000;
    private static final int ACCESS_CHECK_MS = 5000;
    private static final String STOP = "vn.jovi.assistant.STOP_WAKE";
    private static final String REQUESTED = "requested";
    private static final String SCREEN_OFF = "screen_off_wake";
    private volatile String aliasName = "";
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
    private volatile long pausedUntil;
    private volatile boolean listenWithScreenOff;
    private SharedPreferences preferences;
    private PowerManager.WakeLock cpuLock;
    private boolean screenReceiverRegistered;
    private final BroadcastReceiver screenChange = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (running && !authorized()) stopListening();
            else {
                updateCpuLock();
                signalListener();
            }
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsChanged = (prefs, key) -> {
        if (running && !requested(this)) stopListening();
        else if (WakeAlias.KEY.equals(key)) aliasName = WakeAlias.selected(this);
        else if (SCREEN_OFF.equals(key)) refreshScreenOffMode();
    };
    private final Runnable checkAccess = new Runnable() {
        @Override public void run() {
            if (!running) return;
            if (!authorized()) stopListening();
            else {
                aliasName = WakeAlias.selected(WakeService.this);
                handler.postDelayed(this, ACCESS_CHECK_MS);
            }
        }
    };

    static boolean enabled() {
        WakeService service = current;
        return service != null && service.running;
    }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE);
    }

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
                && notificationsAllowed(context) && TikTokService.configured(context);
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

    static boolean screenOffEnabled(Context context) { return settings(context).getBoolean(SCREEN_OFF, false); }

    static void setScreenOffEnabled(Context context, boolean enabled) {
        settings(context).edit().putBoolean(SCREEN_OFF, enabled).apply();
    }

    static boolean mayListen(boolean interactive, boolean locked, boolean screenOffEnabled) {
        return screenOffEnabled || (interactive && !locked);
    }

    // Screen-off consent covers the local wake phrase only, never a spoken command.
    static boolean canHearCommand(Context context) {
        if (!PolicyConsent.accepted(context)) return false;
        PowerManager power = context.getSystemService(PowerManager.class);
        KeyguardManager keyguard = context.getSystemService(KeyguardManager.class);
        return mayListen(power.isInteractive(), keyguard.isKeyguardLocked() || keyguard.isDeviceLocked(), false);
    }

    static void pauseForCommand() {
        commandGeneration++;
        commandSessions++;
    }

    static void resumeWake() {
        WakeService service = current;
        if (commandSessions > 0 && --commandSessions == 0 && service != null) {
            service.pausedUntil = 0;
            service.signalListener();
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
                long delay = standbyDelay(!listenWithScreenOff && !canHearCommand(this),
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

    static void setOfflineWorker(boolean active) { offlineWorker = active; }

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
    }

    // An earlier thread can still be decoding when Android restarts this service instance.
    private boolean listening() {
        return running && listener == Thread.currentThread();
    }

    private void haltListener() {
        running = false;
        Thread old = listener;
        listener = null;
        if (old != null) old.interrupt(); // Includes a microphone retry wait of up to 15 s.
        handler.removeCallbacks(checkAccess);
        if (screenReceiverRegistered) {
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
        // A null intent is a system restart. Never treat a restart as fresh consent.
        if (!authorized()) {
            stopListening();
            return START_NOT_STICKY;
        }
        if (running) return START_STICKY;
        AppAccess.watch(this);
        createChannel(this);
        PendingIntent open = openApp(this);
        cpuLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Jovi:Hotword");
        cpuLock.setReferenceCounted(false);
        listenWithScreenOff = screenOffEnabled(this);
        Notification notification = notification(open, listenWithScreenOff);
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
        aliasName = WakeAlias.selected(this);
        pausedUntil = 0;
        running = true;
        current = this;
        WakeBootReceiver.clear(this);
        handler.postDelayed(checkAccess, ACCESS_CHECK_MS);
        var screens = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screens.addAction(Intent.ACTION_SCREEN_OFF);
        screens.addAction(Intent.ACTION_USER_PRESENT);
        screens.addAction(NotificationManager.ACTION_APP_BLOCK_STATE_CHANGED);
        screens.addAction(NotificationManager.ACTION_NOTIFICATION_CHANNEL_BLOCK_STATE_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenChange, screens, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenChange, screens);
        screenReceiverRegistered = true;
        updateCpuLock();
        listener = new Thread(this::listen, "Jovi wake word");
        listener.start();
        return START_STICKY;
    }

    private Notification notification(PendingIntent open, boolean screenOff) {
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, WakeService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder builder = new Notification.Builder(this, CHANNEL)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(screenOff ? R.string.wake_screen_off_notification : R.string.wake_waiting))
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
        return builder.build();
    }

    private void refreshScreenOffMode() {
        if (!running || cpuLock == null) return;
        listenWithScreenOff = screenOffEnabled(this);
        updateCpuLock();
        signalListener();
        if (!notificationsAllowed(this)) {
            stopListening();
            return;
        }
        try {
            getSystemService(NotificationManager.class).notify(ID, notification(openApp(this), listenWithScreenOff));
        } catch (SecurityException revoked) {
            stopListening();
        }
    }

    // The lock follows the screen-off period and is also released when the service stops.
    @android.annotation.SuppressLint("WakelockTimeout")
    private void updateCpuLock() {
        if (!running || cpuLock == null) return;
        boolean hold = listenWithScreenOff && !getSystemService(PowerManager.class).isInteractive();
        if (hold && !cpuLock.isHeld()) cpuLock.acquire();
        if (!hold && cpuLock.isHeld()) cpuLock.release();
    }

    private void listen() {
        Thread owner = Thread.currentThread();
        try (Model model = new Model(SpeechModel.directory(this, "jovi-wake-v1", "wake-model.zip",
                "vosk-model-small-en-us-0.15", this::listening).getAbsolutePath())) {
            while (listening()) {
                awaitListening();
                if (!listening()) return;
                String activeName = aliasName;
                WakeAlias alias = new WakeAlias(activeName);
                try (Recognizer recognizer = new Recognizer(model, SAMPLE_RATE, alias.grammar())) {
                    recognizer.setWords(true);
                    capture(recognizer, alias, activeName);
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

    @android.annotation.SuppressLint("MissingPermission")
    private void capture(Recognizer recognizer, WakeAlias alias, String activeName) throws Exception {
        int size = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT);
        if (size <= 0) throw new IllegalStateException("Unsupported wake microphone format: " + size);
        short[] audio = new short[1600];
        int retryDelay = 250;
        Thread owner = Thread.currentThread();
        var stream = new WakeStream(SAMPLE_RATE);
        while (listening() && activeName.equals(aliasName)) {
            awaitListening();
            if (!listening() || !activeName.equals(aliasName)) return;
            if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                throw new SecurityException("Microphone permission revoked");
            }
            long generation = commandGeneration;
            long detectedAt = -1;
            boolean retryCapture = false;
            AudioRecord mic = null;
            if (!capturing.compareAndSet(false, true)) {
                Thread.sleep(100);
                continue;
            }
            try {
                // Publish capture before checking whether a command has claimed the mic.
                if (!listening() || commandSessions > 0 || commandGeneration != generation
                        || (!listenWithScreenOff && !canHearCommand(this))) continue;
                mic = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(size, 6400));
                recognizer.reset();
                if (!listening() || commandSessions != 0 || generation != commandGeneration
                        || (!listenWithScreenOff && !canHearCommand(this))) continue;
                retryCapture = !startCapture(mic);
                stream.newCapture();
                long lastRead = SystemClock.elapsedRealtime();
                while (!retryCapture && listening() && activeName.equals(aliasName) && commandSessions == 0
                        && generation == commandGeneration && pausedUntil <= SystemClock.elapsedRealtime()
                        && (listenWithScreenOff || canHearCommand(this))) {
                    int count = mic.read(audio, 0, audio.length, AudioRecord.READ_NON_BLOCKING);
                    if (count == AudioRecord.ERROR_DEAD_OBJECT || count == AudioRecord.ERROR_INVALID_OPERATION
                            || (count == 0 && WakeStream.stalled(lastRead, SystemClock.elapsedRealtime()))) {
                        retryCapture = true;
                        break;
                    }
                    if (count < 0) throw new IllegalStateException("AudioRecord read: " + count);
                    if (count == 0) {
                        // 60 ms fits the 100 ms read buffer and 200+ ms recorder buffer.
                        Thread.sleep(60);
                        continue;
                    }
                    lastRead = SystemClock.elapsedRealtime();
                    var frame = stream.accept(audio, count);
                    if (frame == WakeStream.Frame.SILENT) continue;
                    if (frame == WakeStream.Frame.RETRY) {
                        retryCapture = true;
                        break;
                    }
                    retryDelay = 250;
                    if (recognizer.acceptWaveForm(audio, count)
                            && alias.detected(new JSONObject(recognizer.getResult()))) {
                        if (!listening()) return;
                        detectedAt = SystemClock.elapsedRealtime();
                        pausedUntil = detectedAt + 16000;
                        break;
                    }
                }
            } finally {
                try {
                    if (mic != null) mic.release();
                } finally {
                    capturing.set(false);
                }
            }
            if (listening() && retryCapture) {
                // Calls and other recorders can hold the microphone for several minutes.
                // Back off while the visible service remains authorized, then try again.
                Thread.sleep(retryDelay);
                retryDelay = nextRetryDelay(retryDelay);
            }
            if (listening() && detectedAt >= 0) {
                long detected = detectedAt;
                handler.post(() -> {
                    if (!running || listener != owner) return;
                    if (!authorized()) {
                        stopListening();
                        return;
                    }
                    if (!currentDetection(detected, SystemClock.elapsedRealtime(), generation,
                            commandGeneration, commandSessions) || !activeName.equals(WakeAlias.selected(this))) {
                        pausedUntil = 0;
                        signalListener();
                        return;
                    }
                    Log.i("Jovi", "Wake phrase detected");
                    try {
                        if (canHearCommand(this)) {
                            if (!TikTokService.showWakePanel()) pausedUntil = 0;
                        } else if (!listenWithScreenOff || !TikTokService.openLockscreenWake()) {
                            pausedUntil = 0;
                        }
                    } catch (RuntimeException error) {
                        Log.w("Jovi", "Could not show wake screen", error);
                        pausedUntil = 0;
                    } finally {
                        signalListener();
                    }
                });
            }
        }
    }

    static boolean currentDetection(long detectedAt, long now, long started, long current, int sessions) {
        return sessions == 0 && started == current && detectedAt >= 0
                && now >= detectedAt && now - detectedAt < 3000;
    }

    static int nextRetryDelay(int delay) {
        return Math.min(Math.max(250, delay), 7500) * 2;
    }

    private static boolean startCapture(AudioRecord mic) {
        if (mic.getState() != AudioRecord.STATE_INITIALIZED) return false;
        try {
            mic.startRecording();
            return mic.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING;
        } catch (IllegalStateException temporarilyUnavailable) {
            return false;
        }
    }

    static boolean isWakePhrase(String value) {
        if (value == null) return false;
        return switch (value) {
            case "jovi jovi", "jovie jovie", "joe vee joe vee", "joe v joe v",
                 "joey joey", "joby joby" -> true;
            default -> false;
        };
    }

    @Override public void onDestroy() {
        haltListener();
        AppAccess.unwatch(this);
        if (preferences != null) preferences.unregisterOnSharedPreferenceChangeListener(settingsChanged);
        if (current == this) {
            current = null;
            TikTokService.dismissWakePanel();
        }
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}

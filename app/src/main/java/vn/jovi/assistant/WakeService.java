package vn.jovi.assistant;

import android.app.*;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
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
    private static final int ZERO_STREAM_RETRIES = 3;
    private static final String SCREEN_OFF = "screen_off_wake";
    private static final String WAKE_GRAMMAR = """
            ["jovi jovi", "joe vee joe vee", "joe v joe v", "joey joey", "joby joby", "[unk]"]
            """;
    private static WakeService current;
    private static volatile int commandSessions;
    private static boolean offlineWorker;
    private static final java.util.concurrent.atomic.AtomicBoolean capturing = new java.util.concurrent.atomic.AtomicBoolean();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean running;
    private volatile long pausedUntil;
    private volatile boolean listenWithScreenOff;
    private SharedPreferences preferences;
    private PowerManager.WakeLock cpuLock;
    private boolean screenReceiverRegistered;
    private final BroadcastReceiver screenChange = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) { updateCpuLock(); }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener settingsChanged = (prefs, key) -> {
        if (SCREEN_OFF.equals(key)) refreshScreenOffMode();
    };

    static boolean enabled() { return current != null; }

    private static SharedPreferences settings(Context context) {
        return context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE);
    }

    static boolean screenOffEnabled(Context context) { return settings(context).getBoolean(SCREEN_OFF, false); }

    static void setScreenOffEnabled(Context context, boolean enabled) {
        settings(context).edit().putBoolean(SCREEN_OFF, enabled).apply();
    }

    static boolean mayListen(boolean interactive, boolean locked, boolean screenOffEnabled) {
        return screenOffEnabled || (interactive && !locked);
    }

    static void pauseForCommand() {
        commandSessions++;
    }

    static void resumeWake() {
        if (--commandSessions == 0 && current != null) current.pausedUntil = 0;
        assert commandSessions >= 0;
    }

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

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (running) return START_NOT_STICKY;
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                CHANNEL, getString(R.string.wake_title), NotificationManager.IMPORTANCE_LOW));
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        preferences = settings(this);
        preferences.registerOnSharedPreferenceChangeListener(settingsChanged);
        cpuLock = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Jovi:Hotword");
        cpuLock.setReferenceCounted(false);
        listenWithScreenOff = screenOffEnabled(this);
        Notification notification = notification(open, listenWithScreenOff);
        if (Build.VERSION.SDK_INT >= 30) {
            startForeground(ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
        } else {
            startForeground(ID, notification);
        }
        running = true;
        current = this;
        var screens = new IntentFilter(Intent.ACTION_SCREEN_ON);
        screens.addAction(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenChange, screens, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(screenChange, screens);
        screenReceiverRegistered = true;
        updateCpuLock();
        new Thread(this::listen, "Jovi wake word").start();
        return START_NOT_STICKY;
    }

    private Notification notification(PendingIntent open, boolean screenOff) {
        return new Notification.Builder(this, CHANNEL)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(screenOff ? R.string.wake_screen_off_notification : R.string.wake_waiting))
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(open)
                .setOngoing(true)
                .build();
    }

    private void refreshScreenOffMode() {
        if (!running || cpuLock == null) return;
        listenWithScreenOff = screenOffEnabled(this);
        updateCpuLock();
        getSystemService(NotificationManager.class).notify(ID, notification(
                PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE),
                listenWithScreenOff));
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
        try (Model model = new Model(SpeechModel.directory(this, "jovi-wake-v1", "wake-model.zip",
                "vosk-model-small-en-us-0.15", () -> running).getAbsolutePath());
             Recognizer recognizer = new Recognizer(model, SAMPLE_RATE, WAKE_GRAMMAR)) {
            int size = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT);
            if (size <= 0) throw new IllegalStateException("Unsupported wake microphone format: " + size);
            PowerManager power = getSystemService(PowerManager.class);
            KeyguardManager keyguard = getSystemService(KeyguardManager.class);
            short[] audio = new short[1600];
            int retryDelay = 250;
            int zeroRetries = 0;
            while (running) {
                if (!listenWithScreenOff && !mayListen(power.isInteractive(), keyguard.isKeyguardLocked(), false)) {
                    Thread.sleep(500);
                    continue;
                }
                if (commandSessions > 0 || pausedUntil > SystemClock.elapsedRealtime()) {
                    Thread.sleep(100);
                    continue;
                }
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                        != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    throw new SecurityException("Microphone permission revoked");
                }
                boolean detected = false;
                boolean retryCapture = false;
                AudioRecord mic = null;
                if (!capturing.compareAndSet(false, true)) {
                    Thread.sleep(100);
                    continue;
                }
                try {
                    // Publish capture before checking whether a command has claimed the mic.
                    if (!running || commandSessions > 0) continue;
                    mic = new AudioRecord(MediaRecorder.AudioSource.MIC, SAMPLE_RATE,
                            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(size, 6400));
                    recognizer.reset();
                    mic.startRecording();
                    if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) {
                        throw new IllegalStateException("Wake microphone did not start recording");
                    }
                    int zeroSamples = 0;
                    int partialSamples = 0;
                    while (running && commandSessions == 0 && pausedUntil <= SystemClock.elapsedRealtime()
                            && (listenWithScreenOff || mayListen(power.isInteractive(), keyguard.isKeyguardLocked(), false))) {
                        int count = mic.read(audio, 0, audio.length, AudioRecord.READ_NON_BLOCKING);
                        if (count == AudioRecord.ERROR_DEAD_OBJECT) {
                            retryCapture = true;
                            break;
                        }
                        if (count < 0) throw new IllegalStateException("AudioRecord read: " + count);
                        if (count == 0) {
                            Thread.sleep(20);
                            continue;
                        }
                        if (zeroRetries < ZERO_STREAM_RETRIES || retryDelay > 250) {
                            if (zeroRetries < ZERO_STREAM_RETRIES) zeroSamples += count;
                            for (int i = 0; i < count; i++) {
                                if (audio[i] != 0) {
                                    zeroSamples = 0;
                                    zeroRetries = 0;
                                    retryDelay = 250;
                                    break;
                                }
                            }
                            // A missing host input can stay silent indefinitely on an emulator.
                            if (zeroRetries < ZERO_STREAM_RETRIES && zeroSamples >= 4 * SAMPLE_RATE) {
                                zeroRetries++;
                                retryCapture = true;
                                break;
                            }
                        }
                        boolean complete = recognizer.acceptWaveForm(audio, count);
                        partialSamples += count;
                        if (!complete && partialSamples < audio.length) continue;
                        partialSamples = 0;
                        var result = new JSONObject(complete ? recognizer.getResult() : recognizer.getPartialResult());
                        if (isWakePhrase(result.optString(complete ? "text" : "partial"))) {
                            detected = true;
                            pausedUntil = SystemClock.elapsedRealtime() + 16000;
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
                if (running && retryCapture) {
                    Thread.sleep(retryDelay);
                    retryDelay = Math.min(retryDelay * 2, 4000);
                }
                if (running && detected) {
                    handler.post(() -> {
                        if (!running) return;
                        if (commandSessions != 0) {
                            pausedUntil = 0;
                            return;
                        }
                        Log.i("Jovi", "Wake phrase detected");
                        try {
                            if (power.isInteractive() && !keyguard.isKeyguardLocked()) {
                                if (!TikTokService.showWakePanel()) pausedUntil = 0;
                            } else if (!listenWithScreenOff || !TikTokService.openLockscreenWake()) {
                                pausedUntil = 0;
                            }
                        } catch (RuntimeException error) {
                            Log.w("Jovi", "Could not show wake screen", error);
                            pausedUntil = 0;
                        }
                    });
                    while (running && pausedUntil > SystemClock.elapsedRealtime()) Thread.sleep(100);
                }
            }
        } catch (Exception | LinkageError error) {
            if (running) {
                Log.e("Jovi", "Wake listener stopped", error);
                handler.post(() -> {
                    android.widget.Toast.makeText(this, R.string.wake_failed, android.widget.Toast.LENGTH_LONG).show();
                    stopSelf();
                });
            }
        }
    }

    static boolean isWakePhrase(String value) {
        return switch (value) {
            case "jovi jovi", "jovie jovie", "joe vee joe vee", "joe v joe v",
                 "joey joey", "joby joby" -> true;
            default -> false;
        };
    }

    @Override public void onDestroy() {
        running = false;
        if (screenReceiverRegistered) unregisterReceiver(screenChange);
        if (preferences != null) preferences.unregisterOnSharedPreferenceChangeListener(settingsChanged);
        if (cpuLock != null && cpuLock.isHeld()) cpuLock.release();
        if (current == this) current = null;
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}

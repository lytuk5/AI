package vn.jovi.assistant;

import android.app.Activity;
import android.app.Application;
import android.media.AudioDeviceCallback;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;

/** Main-thread events that can end a microphone retry wait. */
final class WakeInterruptions extends AudioDeviceCallback implements Application.ActivityLifecycleCallbacks {
    interface Listener {
        void check(boolean sourceRemoved);
    }

    private final Listener listener;
    private boolean watchingDevices;
    private Runnable stopModeWatch;

    WakeInterruptions(Listener listener) {
        this.listener = listener;
    }

    void start(Application app, Handler handler) {
        app.registerActivityLifecycleCallbacks(this);
        AudioManager audio = app.getSystemService(AudioManager.class);
        try {
            audio.registerAudioDeviceCallback(this, handler);
            watchingDevices = true;
            if (Build.VERSION.SDK_INT >= 31) stopModeWatch = watchCalls(app, audio);
        } catch (SecurityException | IllegalStateException unavailable) {
            // Periodic checks and recorder error handling remain available.
            Log.w("JoviWake", "Audio change callbacks unavailable");
        }
    }

    boolean hasModeCallback() { return stopModeWatch != null; }

    @androidx.annotation.RequiresApi(31)
    private Runnable watchCalls(Application app, AudioManager audio) {
        AudioManager.OnModeChangedListener mode = value -> listener.check(false);
        audio.addOnModeChangedListener(app.getMainExecutor(), mode);
        return () -> audio.removeOnModeChangedListener(mode);
    }

    void stop(Application app) {
        app.unregisterActivityLifecycleCallbacks(this);
        if (watchingDevices) {
            watchingDevices = false;
            try {
                app.getSystemService(AudioManager.class).unregisterAudioDeviceCallback(this);
            } catch (IllegalStateException | SecurityException unavailable) {
                Log.w("JoviWake", "Audio device callback already unavailable");
            }
        }
        if (stopModeWatch != null) {
            try {
                stopModeWatch.run();
            } catch (IllegalStateException | SecurityException unavailable) {
                Log.w("JoviWake", "Audio mode callback already unavailable");
            } finally {
                stopModeWatch = null;
            }
        }
    }

    private static boolean hasInput(AudioDeviceInfo[] devices) {
        for (AudioDeviceInfo device : devices) if (device.isSource()) return true;
        return false;
    }

    @Override public void onAudioDevicesAdded(AudioDeviceInfo[] devices) {
        // Registration reports all existing devices too. Keep a healthy mic open.
        if (hasInput(devices)) listener.check(false);
    }

    @Override public void onAudioDevicesRemoved(AudioDeviceInfo[] devices) {
        if (hasInput(devices)) listener.check(true);
    }

    @Override public void onActivityResumed(Activity activity) { listener.check(false); }
    @Override public void onActivityStarted(Activity activity) {}
    @Override public void onActivityPaused(Activity activity) {}
    @Override public void onActivityStopped(Activity activity) {}
    @Override public void onActivityCreated(Activity activity, Bundle state) {}
    @Override public void onActivitySaveInstanceState(Activity activity, Bundle state) {}
    @Override public void onActivityDestroyed(Activity activity) {}
}

package vn.jovi.assistant;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.provider.Settings;

import java.util.function.Consumer;

final class DeviceCommands {
    static boolean handles(String phrase) {
        return DeviceInput.parse(phrase) != null;
    }

    static boolean run(Context context, String phrase, Consumer<String> feedback) {
        var input = DeviceInput.parse(phrase);
        if (input == null) return false;
        if (!WakeService.canHearCommand(context)) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return true;
        }
        String result;
        try {
            result = switch (input.kind()) {
                case PLAY, PAUSE, NEXT, PREVIOUS -> AutomationActions.media(context, input.kind());
                case BRIGHTNESS_SET, BRIGHTNESS_UP, BRIGHTNESS_DOWN -> AutomationActions.light(context, input);
                case INVALID_BRIGHTNESS -> context.getString(R.string.automation_invalid_light);
                case DIRECTIONS -> AutomationActions.directions(context, input.destination());
                case INVALID_DESTINATION -> context.getString(R.string.automation_invalid_place);
                case BATTERY -> battery(context);
                case TORCH_ON, TORCH_OFF -> torch(context, input.kind() == DeviceInput.Kind.TORCH_ON);
                case WIFI_SETTINGS -> settings(context, Settings.ACTION_WIFI_SETTINGS);
                case BLUETOOTH_SETTINGS -> settings(context, Settings.ACTION_BLUETOOTH_SETTINGS);
                case INVALID_VOLUME -> context.getString(R.string.device_volume_invalid);
                case VOLUME_READ, VOLUME_SET, VOLUME_UP, VOLUME_DOWN -> mediaVolume(context, input);
            };
        } catch (CameraAccessException error) {
            result = context.getString(R.string.device_torch_busy);
        } catch (SecurityException | IllegalArgumentException | IllegalStateException
                 | UnsupportedOperationException | ActivityNotFoundException error) {
            result = context.getString(R.string.device_unavailable);
        }
        feedback.accept(result);
        return true;
    }

    private static String battery(Context context) {
        BatteryManager battery = context.getSystemService(BatteryManager.class);
        if (battery == null) return context.getString(R.string.device_unavailable);
        int percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        if (percent < 0 || percent > 100) return context.getString(R.string.device_unavailable);
        return context.getString(battery.isCharging() ? R.string.device_charging : R.string.device_battery, percent);
    }

    private static String torch(Context context, boolean enabled) throws CameraAccessException {
        CameraManager cameras = context.getSystemService(CameraManager.class);
        if (cameras == null || !context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) {
            return context.getString(R.string.device_no_flash);
        }
        for (String id : cameras.getCameraIdList()) {
            var info = cameras.getCameraCharacteristics(id);
            if (Boolean.TRUE.equals(info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))
                    && Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(info.get(CameraCharacteristics.LENS_FACING))) {
                cameras.setTorchMode(id, enabled);
                return context.getString(enabled ? R.string.device_flash_on : R.string.device_flash_off);
            }
        }
        return context.getString(R.string.device_no_flash);
    }

    private static String mediaVolume(Context context, DeviceInput input) {
        AudioManager audio = context.getSystemService(AudioManager.class);
        if (audio == null || (audio.isVolumeFixed() && input.kind() != DeviceInput.Kind.VOLUME_READ)) {
            return context.getString(R.string.device_unavailable);
        }
        int stream = AudioManager.STREAM_MUSIC;
        int max = audio.getStreamMaxVolume(stream);
        int min = audio.getStreamMinVolume(stream);
        if (max <= min) return context.getString(R.string.device_unavailable);
        switch (input.kind()) {
            case VOLUME_SET -> {
                int value = min + Math.round(input.percent() * (max - min) / 100f);
                audio.setStreamVolume(stream, value, AudioManager.FLAG_SHOW_UI);
            }
            case VOLUME_UP -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
            case VOLUME_DOWN -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            default -> { }
        }
        // Report the effective value, including any rounding or hearing-safety cap applied by Android.
        int current = Math.max(min, audio.getStreamVolume(stream));
        return context.getString(R.string.device_volume, Math.round((current - min) * 100f / (max - min)));
    }

    private static String settings(Context context, String action) {
        // Android owns the actual switch. Restrict the destination to an approved system activity.
        Intent intent = new Intent(action);
        var resolved = context.getPackageManager().resolveActivity(intent,
                PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
        if (resolved == null || resolved.activityInfo == null || !resolved.activityInfo.exported
                || "android".equals(resolved.activityInfo.packageName)) {
            return context.getString(R.string.device_unavailable);
        }
        String target = resolved.activityInfo.packageName;
        if (!AppPolicy.canLaunch(context, target)) return context.getString(R.string.app_policy_blocked);
        intent.setClassName(target, resolved.activityInfo.name);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
        return context.getString(Settings.ACTION_WIFI_SETTINGS.equals(action)
                ? R.string.device_wifi : R.string.device_bluetooth);
    }
}

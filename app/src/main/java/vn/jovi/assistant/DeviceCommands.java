package vn.jovi.assistant;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.pm.PackageManager;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.provider.Settings;

import java.util.function.Consumer;

final class DeviceCommands {
    /** A sequence stops on the first failure, independently of the user's language. */
    record Result(boolean success, String message) {
        static Result failed(Context context, int id) { return new Result(false, context.getString(id)); }
    }

    static boolean handles(String phrase) {
        return DeviceInput.parse(phrase) != null;
    }

    static boolean run(Context context, String phrase, Consumer<String> feedback) {
        var input = DeviceInput.parse(phrase);
        if (input == null) return false;
        if (localOnly(input)) {
            feedback.accept(local(context, input).message());
            return true;
        }
        if (!WakeService.canHearCommand(context)) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return true;
        }
        String result;
        try {
            result = switch (input.kind()) {
                case PLAY, PAUSE, NEXT, PREVIOUS -> AutomationActions.media(context, input.kind());
                case INVALID_BRIGHTNESS -> context.getString(R.string.automation_invalid_light);
                case DIRECTIONS -> AutomationActions.directions(context, input.destination());
                case INVALID_DESTINATION -> context.getString(R.string.automation_invalid_place);
                case WIFI_SETTINGS -> DeviceTarget.settings(context, Settings.ACTION_WIFI_SETTINGS).open(context).message();
                case BLUETOOTH_SETTINGS -> DeviceTarget.bluetooth(context).open(context).message();
                case INVALID_VOLUME -> context.getString(R.string.device_volume_invalid);
                default -> context.getString(R.string.device_unavailable);
            };
        } catch (SecurityException | IllegalArgumentException | IllegalStateException
                 | UnsupportedOperationException | ActivityNotFoundException error) {
            result = context.getString(R.string.device_unavailable);
        }
        feedback.accept(result);
        return true;
    }

    // Only these actions can run in the local portion of a sequence.
    static boolean localOnly(DeviceInput input) {
        return input != null && switch (input.kind()) {
            case BATTERY, TORCH_ON, TORCH_OFF, VOLUME_READ, VOLUME_UP, VOLUME_DOWN, VOLUME_SET,
                    BRIGHTNESS_UP, BRIGHTNESS_DOWN, BRIGHTNESS_SET -> true;
            default -> false;
        };
    }

    static Result local(Context context, DeviceInput input) {
        if (!WakeService.canHearCommand(context)) return Result.failed(context, R.string.wake_unlock);
        try {
            return switch (input.kind()) {
                case BATTERY -> battery(context);
                case TORCH_ON, TORCH_OFF -> torch(context, input.kind() == DeviceInput.Kind.TORCH_ON);
                case VOLUME_READ, VOLUME_SET, VOLUME_UP, VOLUME_DOWN -> mediaVolume(context, input);
                case BRIGHTNESS_SET, BRIGHTNESS_UP, BRIGHTNESS_DOWN -> AutomationActions.light(context, input);
                default -> Result.failed(context, R.string.device_unavailable);
            };
        } catch (CameraAccessException error) {
            return Result.failed(context, R.string.device_torch_busy);
        } catch (SecurityException | IllegalArgumentException | IllegalStateException | UnsupportedOperationException error) {
            return Result.failed(context, R.string.device_unavailable);
        }
    }

    private static Result battery(Context context) {
        BatteryManager battery = context.getSystemService(BatteryManager.class);
        if (battery == null) return Result.failed(context, R.string.device_unavailable);
        int percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        if (percent < 0 || percent > 100) return Result.failed(context, R.string.device_unavailable);
        return new Result(true, context.getString(battery.isCharging() ? R.string.device_charging : R.string.device_battery, percent));
    }

    private static Result torch(Context context, boolean enabled) throws CameraAccessException {
        CameraManager cameras = context.getSystemService(CameraManager.class);
        if (cameras == null || !context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) {
            return Result.failed(context, R.string.device_no_flash);
        }
        for (String id : cameras.getCameraIdList()) {
            var info = cameras.getCameraCharacteristics(id);
            if (Boolean.TRUE.equals(info.get(CameraCharacteristics.FLASH_INFO_AVAILABLE))
                    && Integer.valueOf(CameraCharacteristics.LENS_FACING_BACK).equals(info.get(CameraCharacteristics.LENS_FACING))) {
                cameras.setTorchMode(id, enabled);
                return new Result(true, context.getString(enabled ? R.string.device_flash_on : R.string.device_flash_off));
            }
        }
        return Result.failed(context, R.string.device_no_flash);
    }

    private static Result mediaVolume(Context context, DeviceInput input) {
        AudioManager audio = context.getSystemService(AudioManager.class);
        if (audio == null || (audio.isVolumeFixed() && input.kind() != DeviceInput.Kind.VOLUME_READ)) {
            return Result.failed(context, R.string.device_unavailable);
        }
        int stream = AudioManager.STREAM_MUSIC;
        int max = audio.getStreamMaxVolume(stream);
        int min = audio.getStreamMinVolume(stream);
        if (max <= min) return Result.failed(context, R.string.device_unavailable);
        int target = input.kind() == DeviceInput.Kind.VOLUME_SET ? volumeIndex(input.percent(), min, max) : -1;
        switch (input.kind()) {
            case VOLUME_SET -> audio.setStreamVolume(stream, target, AudioManager.FLAG_SHOW_UI);
            case VOLUME_UP -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI);
            case VOLUME_DOWN -> audio.adjustStreamVolume(stream, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI);
            default -> { }
        }
        // Report the effective value, including any rounding or hearing-safety cap applied by Android.
        int current = Math.max(min, audio.getStreamVolume(stream));
        boolean reached = target < 0 || target == current;
        return new Result(reached, context.getString(reached ? R.string.device_volume : R.string.sequence_volume_limited,
                Math.round((current - min) * 100f / (max - min))));
    }

    static int volumeIndex(int percent, int min, int max) {
        return min + Math.round(percent * (max - min) / 100f);
    }
}

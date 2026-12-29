package vn.jovi.assistant;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.provider.Settings;

import java.util.Objects;

final class AutomationActions {
    private static final String MAPS = "com.google.android.apps.maps";

    // Ephemeral only. Keep the exact media session and Maps activity selected at review time.
    record Prepared(DeviceInput input, MediaController player, ComponentName map, long installed, int problem) {
        Prepared(DeviceInput input, int problem) { this(input, null, null, 0, problem); }

        int changed(Prepared reviewed) {
            if (problem != 0) return problem;
            if (!input.equals(reviewed.input) || installed != reviewed.installed || !Objects.equals(map, reviewed.map))
                return R.string.sequence_target_changed;
            if (player == null && reviewed.player == null) return 0;
            if (player == null || reviewed.player == null
                    || !player.getPackageName().equals(reviewed.player.getPackageName())
                    || !player.getSessionToken().equals(reviewed.player.getSessionToken()))
                return R.string.automation_player_changed;
            return 0;
        }
    }

    static Prepared prepare(Context context, DeviceInput input) {
        if (!WakeService.canHearCommand(context)) return new Prepared(input, R.string.wake_unlock);
        try {
            return switch (input.kind()) {
                case PLAY, PAUSE, NEXT, PREVIOUS -> preparePlayer(context, input);
                case DIRECTIONS -> prepareRoute(context, input);
                case BRIGHTNESS_SET, BRIGHTNESS_UP, BRIGHTNESS_DOWN -> new Prepared(input, lightProblem(context));
                case VOLUME_SET, VOLUME_UP, VOLUME_DOWN -> {
                    var audio = context.getSystemService(AudioManager.class);
                    yield new Prepared(input, audio == null || audio.isVolumeFixed()
                            ? R.string.device_unavailable : 0);
                }
                case TORCH_ON, TORCH_OFF -> new Prepared(input, context.getPackageManager()
                        .hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH) ? 0 : R.string.device_no_flash);
                case BATTERY, VOLUME_READ -> new Prepared(input, 0);
                default -> new Prepared(input, R.string.device_unavailable);
            };
        } catch (PackageManager.NameNotFoundException | SecurityException | IllegalStateException
                 | IllegalArgumentException | UnsupportedOperationException error) {
            return new Prepared(input, R.string.device_unavailable);
        }
    }

    static DeviceCommands.Result execute(Context context, Prepared reviewed) {
        if (reviewed.problem() != 0) return DeviceCommands.Result.failed(context, reviewed.problem());
        var current = prepare(context, reviewed.input());
        int changed = current.changed(reviewed);
        if (changed != 0) return DeviceCommands.Result.failed(context, changed);
        try {
            if (!WakeService.canHearCommand(context)) return DeviceCommands.Result.failed(context, R.string.wake_unlock);
            if (current.map() != null) {
                Intent intent = routeIntent(current.input().destination()).setComponent(current.map());
                if (!(context instanceof android.app.Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(intent);
                return new DeviceCommands.Result(true, context.getString(R.string.automation_route_sent));
            }
            if (current.player() != null) {
                var controls = current.player().getTransportControls();
                switch (current.input().kind()) {
                    case PLAY -> controls.play();
                    case PAUSE -> controls.pause();
                    case NEXT -> controls.skipToNext();
                    case PREVIOUS -> controls.skipToPrevious();
                    default -> throw new IllegalArgumentException();
                }
                // TransportControls has no acknowledgement of actual playback.
                return new DeviceCommands.Result(true, context.getString(R.string.automation_sent));
            }
            return DeviceCommands.local(context, current.input());
        } catch (android.content.ActivityNotFoundException | SecurityException | IllegalArgumentException
                 | IllegalStateException | UnsupportedOperationException error) {
            return DeviceCommands.Result.failed(context, current.map() != null
                    ? R.string.automation_no_maps : R.string.device_unavailable);
        }
    }

    static String media(Context context, DeviceInput.Kind action) {
        return execute(context, prepare(context, new DeviceInput(action, -1))).message();
    }

    private static Prepared preparePlayer(Context context, DeviceInput input) throws PackageManager.NameNotFoundException {
        var listener = new ComponentName(context, MessageNotifications.class);
        var notifications = context.getSystemService(NotificationManager.class);
        if (notifications == null || !notifications.isNotificationListenerAccessGranted(listener))
            return new Prepared(input, R.string.automation_listener);
        var service = context.getSystemService(MediaSessionManager.class);
        if (service == null) return new Prepared(input, R.string.device_unavailable);
        var sessions = service.getActiveSessions(listener);
        if (sessions.isEmpty()) return new Prepared(input, R.string.automation_no_player);
        // Android puts its preferred player first. Never redirect a denied action to another app.
        var player = sessions.get(0);
        String pkg = player.getPackageName();
        if (!AppPolicy.canControl(context, pkg)) return new Prepared(input, R.string.automation_control);
        var state = player.getPlaybackState();
        long required = switch (input.kind()) {
            case PLAY -> PlaybackState.ACTION_PLAY;
            case PAUSE -> PlaybackState.ACTION_PAUSE;
            case NEXT -> PlaybackState.ACTION_SKIP_TO_NEXT;
            case PREVIOUS -> PlaybackState.ACTION_SKIP_TO_PREVIOUS;
            default -> throw new IllegalArgumentException();
        };
        if (state == null || (state.getActions() & required) == 0)
            return new Prepared(input, R.string.automation_unsupported);
        return new Prepared(input, player, null, context.getPackageManager().getPackageInfo(pkg, 0).firstInstallTime, 0);
    }

    private static int lightProblem(Context context) {
        if (!Settings.System.canWrite(context)) return R.string.automation_permission;
        return Settings.System.getInt(context.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
                == Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL ? 0 : R.string.automation_auto;
    }

    static DeviceCommands.Result light(Context context, DeviceInput input) {
        int problem = lightProblem(context);
        if (problem != 0) return DeviceCommands.Result.failed(context, problem);
        var resolver = context.getContentResolver();
        String key = Settings.System.SCREEN_BRIGHTNESS;
        int current = Settings.System.getInt(resolver, key, -1);
        if (current < 0 || current > 255) return DeviceCommands.Result.failed(context, R.string.device_unavailable);
        int value = switch (input.kind()) {
            case BRIGHTNESS_SET -> Math.round(input.percent() * 2.55f);
            case BRIGHTNESS_UP -> Math.min(255, current + 26);
            case BRIGHTNESS_DOWN -> Math.min(current, Math.max(13, current - 26));
            default -> throw new IllegalArgumentException();
        };
        if (value < 13 || value > 255 || !Settings.System.putInt(resolver, key, value))
            return DeviceCommands.Result.failed(context, R.string.device_unavailable);
        int actual = Settings.System.getInt(resolver, key, -1);
        if (actual < 0 || actual > 255) return DeviceCommands.Result.failed(context, R.string.device_unavailable);
        return new DeviceCommands.Result(actual == value, context.getString(actual == value
                ? R.string.automation_light_result : R.string.automation_limited_light, Math.round(actual / 2.55f)));
    }

    static String directions(Context context, String place) {
        return execute(context, prepare(context, new DeviceInput(DeviceInput.Kind.DIRECTIONS, -1, place))).message();
    }

    private static Intent routeIntent(String place) {
        Uri uri = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
                .appendQueryParameter("api", "1").appendQueryParameter("destination", place)
                .appendQueryParameter("travelmode", "driving").build();
        return new Intent(Intent.ACTION_VIEW, uri).setPackage(MAPS);
    }

    private static Prepared prepareRoute(Context context, DeviceInput input) throws PackageManager.NameNotFoundException {
        if (!MapRequest.safe(input.destination())) return new Prepared(input, R.string.automation_invalid_place);
        var manager = context.getPackageManager();
        var match = manager.resolveActivity(routeIntent(input.destination()), PackageManager.MATCH_DEFAULT_ONLY);
        var info = match == null ? null : match.activityInfo;
        if (info == null || !info.enabled || !info.exported || !MAPS.equals(info.packageName))
            return new Prepared(input, R.string.automation_no_maps);
        if (!AppPolicy.canLaunch(context, MAPS)) return new Prepared(input, R.string.app_policy_blocked);
        return new Prepared(input, null, new ComponentName(MAPS, info.name), manager.getPackageInfo(MAPS, 0).firstInstallTime, 0);
    }
}

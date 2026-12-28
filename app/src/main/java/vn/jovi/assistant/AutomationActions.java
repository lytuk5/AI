package vn.jovi.assistant;

import android.app.NotificationManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.provider.Settings;

final class AutomationActions {
    static String media(Context context, DeviceInput.Kind action) {
        var listener = new ComponentName(context, MessageNotifications.class);
        var notifications = context.getSystemService(NotificationManager.class);
        if (notifications == null || !notifications.isNotificationListenerAccessGranted(listener))
            return context.getString(R.string.automation_listener);
        var service = context.getSystemService(MediaSessionManager.class);
        if (service == null) return context.getString(R.string.device_unavailable);
        var sessions = service.getActiveSessions(listener);
        if (sessions.isEmpty()) return context.getString(R.string.automation_no_player);
        // Android puts its preferred player first. Never redirect a denied action to another app.
        var player = sessions.get(0);
        if (!AppPolicy.canControl(context, player.getPackageName()))
            return context.getString(R.string.automation_control);
        var state = player.getPlaybackState();
        long required = switch (action) {
            case PLAY -> PlaybackState.ACTION_PLAY;
            case PAUSE -> PlaybackState.ACTION_PAUSE;
            case NEXT -> PlaybackState.ACTION_SKIP_TO_NEXT;
            case PREVIOUS -> PlaybackState.ACTION_SKIP_TO_PREVIOUS;
            default -> throw new IllegalArgumentException();
        };
        if (state == null || (state.getActions() & required) == 0)
            return context.getString(R.string.automation_unsupported);
        var controls = player.getTransportControls();
        switch (action) {
            case PLAY -> controls.play();
            case PAUSE -> controls.pause();
            case NEXT -> controls.skipToNext();
            case PREVIOUS -> controls.skipToPrevious();
            default -> throw new IllegalArgumentException();
        }
        return context.getString(R.string.automation_sent);
    }

    static String light(Context context, DeviceInput input) {
        if (!Settings.System.canWrite(context)) return context.getString(R.string.automation_permission);
        var resolver = context.getContentResolver();
        if (Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, -1)
                != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
            return context.getString(R.string.automation_auto);
        String key = Settings.System.SCREEN_BRIGHTNESS;
        int current = Settings.System.getInt(resolver, key, -1);
        if (current < 0 || current > 255) return context.getString(R.string.device_unavailable);
        int value = switch (input.kind()) {
            case BRIGHTNESS_SET -> Math.round(input.percent() * 2.55f);
            case BRIGHTNESS_UP -> Math.min(255, current + 26);
            case BRIGHTNESS_DOWN -> Math.min(current, Math.max(13, current - 26));
            default -> throw new IllegalArgumentException();
        };
        if (value < 13 || value > 255 || !Settings.System.putInt(resolver, key, value))
            return context.getString(R.string.device_unavailable);
        int actual = Settings.System.getInt(resolver, key, -1);
        if (actual < 0 || actual > 255) return context.getString(R.string.device_unavailable);
        return context.getString(R.string.automation_light_result, Math.round(actual / 2.55f));
    }

    static String directions(Context context, String place) {
        if (!MapRequest.safe(place)) return context.getString(R.string.automation_invalid_place);
        String maps = "com.google.android.apps.maps";
        Uri uri = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
                .appendQueryParameter("api", "1").appendQueryParameter("destination", place)
                .appendQueryParameter("travelmode", "driving").build();
        Intent intent = new Intent(Intent.ACTION_VIEW, uri).setPackage(maps);
        if (intent.resolveActivity(context.getPackageManager()) == null)
            return context.getString(R.string.automation_no_maps);
        if (!AppPolicy.canLaunch(context, maps)) return context.getString(R.string.app_policy_blocked);
        if (!(context instanceof android.app.Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
        return context.getString(R.string.automation_route_sent);
    }
}

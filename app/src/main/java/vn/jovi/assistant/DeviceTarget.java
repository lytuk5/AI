package vn.jovi.assistant;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.provider.Settings;

/** Immutable destination for a user-approved, explicit Android activity launch. */
record DeviceTarget(String action, String packageName, String className, long installed, int problem) {
    private static DeviceTarget unavailable(int reason) {
        return new DeviceTarget("", "", "", 0L, reason);
    }

    boolean available() { return problem == 0; }

    DeviceTarget checkedAgainst(DeviceTarget reviewed) {
        if (!available() || equals(reviewed)) return this;
        return unavailable(R.string.sequence_target_changed);
    }

    private static DeviceTarget approved(Context context, String action, ActivityInfo info)
            throws PackageManager.NameNotFoundException {
        int problem = AppPolicy.launchProblem(context, info.packageName);
        if (problem != 0) return unavailable(problem);
        long installed = context.getPackageManager().getPackageInfo(info.packageName, 0).firstInstallTime;
        return new DeviceTarget(action, info.packageName, info.name, installed, 0);
    }

    static DeviceTarget app(Context context, String canonical) {
        String pkg = AppNames.official(canonical);
        if (pkg.isEmpty()) return unavailable(R.string.app_missing);
        try {
            var launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg);
            ActivityInfo match = null;
            for (var option : context.getPackageManager().queryIntentActivities(launcher, 0)) {
                ActivityInfo info = option.activityInfo;
                if (info == null || !info.exported || !info.enabled || !pkg.equals(info.packageName)) continue;
                if (match != null) return unavailable(R.string.sequence_ambiguous_app);
                match = info;
            }
            return match == null ? unavailable(R.string.app_missing) : approved(context, Intent.ACTION_MAIN, match);
        } catch (SecurityException denied) {
            return unavailable(R.string.app_policy_blocked);
        } catch (PackageManager.NameNotFoundException | IllegalArgumentException error) {
            return unavailable(R.string.app_missing);
        }
    }

    static DeviceTarget bluetooth(Context context) {
        var target = settings(context, Settings.ACTION_BLUETOOTH_SETTINGS);
        // Some OEMs have no dedicated Bluetooth page. A denied target stays denied.
        if (target.problem == R.string.device_unavailable) return settings(context, Settings.ACTION_SETTINGS);
        return target;
    }

    static DeviceTarget settings(Context context, String action) {
        try {
            var resolved = context.getPackageManager().resolveActivity(new Intent(action),
                    PackageManager.MATCH_DEFAULT_ONLY | PackageManager.MATCH_SYSTEM_ONLY);
            var info = resolved == null ? null : resolved.activityInfo;
            if (info == null || !info.exported || !info.enabled || "android".equals(info.packageName))
                return unavailable(R.string.device_unavailable);
            return approved(context, action, info);
        } catch (SecurityException denied) {
            return unavailable(R.string.app_policy_blocked);
        } catch (PackageManager.NameNotFoundException | IllegalArgumentException error) {
            return unavailable(R.string.device_unavailable);
        }
    }

    DeviceCommands.Result open(Context context) {
        if (!available()) return DeviceCommands.Result.failed(context, problem);
        if (!WakeService.canHearCommand(context)) return DeviceCommands.Result.failed(context, R.string.wake_unlock);
        try {
            int problem = AppPolicy.launchProblem(context, packageName);
            if (problem != 0) return DeviceCommands.Result.failed(context, problem);
            Intent intent = new Intent(action).setClassName(packageName, className);
            if (Intent.ACTION_MAIN.equals(action)) intent.addCategory(Intent.CATEGORY_LAUNCHER);
            if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            int result = switch (action) {
                case Settings.ACTION_WIFI_SETTINGS -> R.string.device_wifi;
                case Settings.ACTION_BLUETOOTH_SETTINGS -> R.string.device_bluetooth;
                case Settings.ACTION_SETTINGS -> R.string.sequence_bluetooth_manual;
                default -> R.string.opened;
            };
            return new DeviceCommands.Result(true, context.getString(result));
        } catch (ActivityNotFoundException | SecurityException | IllegalArgumentException
                 | IllegalStateException | UnsupportedOperationException error) {
            return DeviceCommands.Result.failed(context, R.string.device_unavailable);
        }
    }
}

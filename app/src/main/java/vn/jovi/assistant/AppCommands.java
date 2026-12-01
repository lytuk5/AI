package vn.jovi.assistant;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.text.TextUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.regex.Pattern;

final class AppCommands {
    private static final Pattern OPEN_APP = Pattern.compile(
            "^(?:m[ởo](?: [ứu]ng d[ụu]ng)?|v[àa]o(?: [ứu]ng d[ụu]ng)?|open(?: (?:the )?app(?:lication)?)?) (.+)$");

    static void run(Context context, String phrase, Consumer<String> feedback) {
        if (context.getSystemService(KeyguardManager.class).isDeviceLocked()) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return;
        }
        if (YouTubeSearch.handle(context, phrase, false, feedback)) return;
        String command = CommandParser.appCommand(phrase);
        if (command.equals("open messages")) {
            if (!AppAccess.allows(context, "SMS")) {
                feedback.accept(context.getString(R.string.access_required));
                return;
            }
            Intent sms = AppPolicy.smsIntent();
            ComponentName target = sms.resolveActivity(context.getPackageManager());
            if (target == null || "android".equals(target.getPackageName())) {
                feedback.accept(context.getString(R.string.no_sms));
            } else if (!AppPolicy.canLaunch(context, target.getPackageName())) {
                feedback.accept(context.getString(R.string.app_policy_blocked));
            } else {
                feedback.accept(context.getString(launch(context, sms.setComponent(target))
                        ? R.string.opened : R.string.no_sms));
            }
            return;
        }
        String[] packages = switch (command) {
            case "open tiktok" -> TikTokService.PACKAGES;
            case "open youtube" -> new String[]{YouTubeSearch.PACKAGE};
            case "open messenger" -> new String[]{"com.facebook.orca"};
            case "open zalo" -> new String[]{"com.zing.zalo"};
            case "open whatsapp" -> new String[]{"com.whatsapp"};
            default -> new String[0];
        };
        for (String name : packages) {
            Intent intent = context.getPackageManager().getLaunchIntentForPackage(name);
            if (!hasAccess(context, name, feedback)) return;
            if (intent == null) continue;
            if (!canLaunch(context, name, feedback)) return;
            if (!launch(context, intent)) continue;
            feedback.accept(context.getString(R.string.opened));
            return;
        }
        if (packages.length == 0) openByLabel(context, CommandParser.command(phrase), phrase, feedback);
        else feedback.accept(context.getString(R.string.app_missing));
    }

    private static void openByLabel(Context context, String command, String phrase, Consumer<String> feedback) {
        var request = OPEN_APP.matcher(command);
        if (!request.matches()) {
            feedback.accept(context.getString(R.string.unsupported, phrase));
            return;
        }

        String label = AppPolicy.normalizeLabel(request.group(1));
        String foldedLabel = AppPolicy.foldLabel(label);
        PackageManager manager = context.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String, ResolveInfo> exact = new LinkedHashMap<>();
        Map<String, ResolveInfo> folded = new LinkedHashMap<>();
        for (ResolveInfo result : manager.queryIntentActivities(launcher, 0)) {
            if (!result.activityInfo.exported) continue;
            String name = result.activityInfo.packageName;
            String activityLabel = result.loadLabel(manager).toString();
            String appLabel = result.activityInfo.applicationInfo.loadLabel(manager).toString();
            if (AppPolicy.normalizeLabel(activityLabel).equals(label) || AppPolicy.normalizeLabel(appLabel).equals(label)) {
                exact.putIfAbsent(name, result);
            } else if (AppPolicy.foldLabel(activityLabel).equals(foldedLabel)
                    || AppPolicy.foldLabel(appLabel).equals(foldedLabel)) {
                folded.putIfAbsent(name, result);
            }
        }

        Map<String, ResolveInfo> matches = exact.isEmpty() ? folded : exact;
        if (matches.isEmpty()) {
            feedback.accept(context.getString(R.string.app_missing));
        } else if (matches.size() > 1) {
            var labels = new ArrayList<String>();
            for (var match : matches.entrySet()) {
                labels.add(match.getValue().loadLabel(manager) + " (" + match.getKey() + ")");
            }
            feedback.accept(context.getString(R.string.app_name_ambiguous, TextUtils.join(", ", labels)));
        } else {
            var result = matches.values().iterator().next();
            String name = result.activityInfo.packageName;
            if (!hasAccess(context, name, feedback) || !canLaunch(context, name, feedback)) return;
            Intent intent = launcher.setClassName(name, result.activityInfo.name);
            feedback.accept(context.getString(launch(context, intent) ? R.string.opened : R.string.app_missing));
        }
    }

    private static boolean hasAccess(Context context, String packageName, Consumer<String> feedback) {
        if (AppPolicy.allowsKnownApp(context, packageName)) return true;
        feedback.accept(context.getString(R.string.access_required));
        return false;
    }

    private static boolean canLaunch(Context context, String packageName, Consumer<String> feedback) {
        if (AppPolicy.canLaunch(context, packageName)) return true;
        feedback.accept(context.getString(R.string.app_policy_blocked));
        return false;
    }

    private static boolean launch(Context context, Intent intent) {
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            return true;
        } catch (ActivityNotFoundException | SecurityException error) {
            return false;
        }
    }
}

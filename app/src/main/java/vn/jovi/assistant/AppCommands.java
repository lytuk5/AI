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

    static String label(String phrase) {
        return OPEN_APP.matcher(CommandParser.command(phrase)).replaceFirst("$1");
    }

    static boolean opensApp(String phrase) {
        return OPEN_APP.matcher(CommandParser.command(phrase)).matches();
    }

    // The only path allowed to launch an app without a confirmation.
    // Keep it separate from search, device commands and all other effects.
    static void launchOnly(Context context, String phrase, Consumer<String> feedback, CommandLookup lookup,
                           CommandSession session, Consumer<String> ask) {
        if (!WakeService.canHearCommand(context)) {
            feedback.accept(context.getString(R.string.wake_unlock));
        } else if (opensApp(phrase)) {
            String target = label(phrase);
            if (CommandParser.appCommand(phrase).equals("open messages")) {
                openApp(context, phrase, feedback, null);
                return;
            }
            lookup.start(context, signal -> resolveLabel(context, target, signal), result -> {
                if (result.blocked) feedback.accept(context.getString(R.string.app_policy_blocked));
                else if (result.review && !result.matches.isEmpty())
                    session.reviewApps(context, result.matches, ask, feedback);
                else openResolved(context, result.matches, feedback);
            }, feedback);
        } else {
            feedback.accept(context.getString(R.string.command_cancelled));
        }
    }

    static void run(Context context, String phrase, Consumer<String> feedback) {
        run(context, phrase, feedback, null);
    }

    static void run(Context context, String phrase, Consumer<String> feedback, Consumer<String> askQuestion) {
        if (context.getSystemService(KeyguardManager.class).isDeviceLocked()) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return;
        }
        if (YouTubeSearch.handle(context, phrase, false, feedback)) return;
        openApp(context, phrase, feedback, askQuestion);
    }

    private static void openApp(Context context, String phrase, Consumer<String> feedback, Consumer<String> askQuestion) {
        String command = CommandParser.appCommand(phrase);
        if (command.equals("open messages")) {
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
            if (intent == null) continue;
            if (!canLaunch(context, name, feedback)) return;
            if (!launch(context, intent)) continue;
            feedback.accept(context.getString(R.string.opened));
            return;
        }
        if (packages.length == 0) {
            String originalCommand = CommandParser.command(phrase);
            boolean open = OPEN_APP.matcher(originalCommand).matches();
            if (!open && QuestionRoute.classify(phrase) == QuestionRoute.PRIVATE) {
                feedback.accept(context.getString(R.string.local_not_sent));
            } else if (askQuestion != null && !open && GeminiQuestion.isQuestion(phrase)) {
                askQuestion.accept(CommandParser.stripWakeWord(phrase));
            } else {
                feedback.accept(context.getString(R.string.unsupported, phrase));
            }
        }
        else feedback.accept(context.getString(R.string.app_missing));
    }

    // Resolve common system tools across app and device languages. Only use
    // exported launcher entries from the OS, and still require app approval.
    static String systemAlias(String name) {
        return switch (AppPolicy.foldLabel(name)) {
            case "settings", "cai dat", "cai dat dien thoai" -> "settings";
            case "clock", "dong ho" -> "clock";
            case "calculator", "may tinh", "may tinh bo tui" -> "calculator";
            case "calendar", "lich" -> "calendar";
            case "camera", "may anh", "may chup anh" -> "camera";
            case "phone", "dien thoai" -> "phone";
            case "contacts", "danh ba" -> "contacts";
            case "photos", "gallery", "thu vien", "thu vien anh", "anh" -> "gallery";
            case "files", "tep", "tep cua toi", "quan ly tep" -> "files";
            default -> "";
        };
    }

    private static String knownPackage(String pkg) {
        return switch (pkg) {
            case "com.android.settings" -> "settings";
            case "com.android.deskclock", "com.google.android.deskclock", "com.sec.android.app.clockpackage" -> "clock";
            case "com.android.calculator2", "com.google.android.calculator", "com.sec.android.app.popupcalculator" -> "calculator";
            case "com.android.calendar", "com.google.android.calendar", "com.samsung.android.calendar" -> "calendar";
            case "com.android.camera2", "com.android.camera", "com.google.android.GoogleCamera", "com.sec.android.app.camera" -> "camera";
            case "com.android.dialer", "com.google.android.dialer", "com.samsung.android.dialer" -> "phone";
            case "com.android.contacts", "com.google.android.contacts", "com.samsung.android.contacts" -> "contacts";
            case "com.google.android.apps.photos", "com.android.gallery3d", "com.sec.android.gallery3d" -> "gallery";
            case "com.android.documentsui", "com.google.android.documentsui", "com.sec.android.app.myfiles" -> "files";
            default -> "";
        };
    }

    private record Resolution(Map<String, ResolveInfo> matches, boolean review, boolean blocked) {}

    private static Resolution resolveLabel(Context context, String target,
            android.os.CancellationSignal signal) {
        String label = AppPolicy.normalizeLabel(target);
        String foldedLabel = AppPolicy.foldLabel(label);
        PackageManager manager = context.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        Map<String, ResolveInfo> exact = new LinkedHashMap<>();
        Map<String, ResolveInfo> folded = new LinkedHashMap<>();
        String alias = systemAlias(label);
        String canonical = AppNames.alias(label);
        String official = AppNames.official(canonical);
        boolean known = !canonical.isEmpty();
        boolean allowedTypo = AppNames.safe(label);
        var suggestions = new LinkedHashMap<String, ResolveInfo>();
        var named = new LinkedHashMap<String, ResolveInfo>();
        var variants = new LinkedHashMap<String, ResolveInfo>();
        var direct = new LinkedHashMap<String, ResolveInfo>();
        boolean blocked = AppPolicy.financialName(label);
        Map<String, ResolveInfo> systemMatches = new LinkedHashMap<>();
        for (ResolveInfo result : manager.queryIntentActivities(launcher, 0)) {
            signal.throwIfCanceled();
            if (result.activityInfo == null || !result.activityInfo.exported) continue;
            String name = result.activityInfo.packageName;
            String activityLabel = result.loadLabel(manager).toString();
            String appLabel = result.activityInfo.applicationInfo.loadLabel(manager).toString();
            boolean exactLabel = AppPolicy.normalizeLabel(activityLabel).equals(label) || AppPolicy.normalizeLabel(appLabel).equals(label);
            boolean accentMatch = AppPolicy.foldLabel(activityLabel).equals(foldedLabel) || AppPolicy.foldLabel(appLabel).equals(foldedLabel);
            boolean trusted = known && (name.equals(official) || (canonical.equals("TikTok")
                    && java.util.Arrays.asList(TikTokService.PACKAGES).contains(name)));
            if (trusted) direct.putIfAbsent(name, result);
            if (exactLabel) exact.putIfAbsent(name, result);
            else if (accentMatch) folded.putIfAbsent(name, result);
            if (allowedTypo || known) {
                String shortName = allowedTypo ? AppNicknames.get(context, name) : "";
                if (!shortName.isEmpty() && AppPolicy.foldLabel(shortName).equals(foldedLabel))
                    named.putIfAbsent(name, result);
                if (known && (trusted || canonical.equalsIgnoreCase(activityLabel) || canonical.equalsIgnoreCase(appLabel)
                        || (canonical+" Lite").equalsIgnoreCase(appLabel) || (canonical+" Lite").equalsIgnoreCase(activityLabel)))
                    variants.putIfAbsent(name, result);
                if (!known && (AppNames.close(label, activityLabel) || AppNames.close(label, appLabel)))
                    suggestions.putIfAbsent(name, result);
            }
            int system = android.content.pm.ApplicationInfo.FLAG_SYSTEM
                    | android.content.pm.ApplicationInfo.FLAG_UPDATED_SYSTEM_APP;
            if (!alias.isEmpty() && (result.activityInfo.applicationInfo.flags & system) != 0
                    && (alias.equals(knownPackage(name)) || alias.equals(systemAlias(activityLabel))
                    || alias.equals(systemAlias(appLabel)))) {
                systemMatches.putIfAbsent(name, result);
            }
        }
        boolean review = false;
        Map<String,ResolveInfo> matches;
        if (!systemMatches.isEmpty()) matches = systemMatches;
        else if (known) {
            // Never silently substitute a similarly named package for a known brand.
            matches = variants;
            review = direct.isEmpty() || !canonical.equalsIgnoreCase(label);
        } else if (!exact.isEmpty()) matches = exact;
        else if (!folded.isEmpty()) matches = folded;
        else {
            matches = suggestions;
            review = true;
        }
        if (!named.isEmpty()) {
            if (matches == suggestions) matches.clear();
            matches.putAll(named);
            review = true;
        }
        boolean hadMatches = !matches.isEmpty();
        var it = matches.keySet().iterator();
        while (it.hasNext()) {
            signal.throwIfCanceled();
            String pkg = it.next();
            if (!AppPolicy.canLaunch(context,pkg)) {
                it.remove();
                if (direct.containsKey(pkg)) blocked = true;
            }
        }
        return new Resolution(matches, review || matches.size()>1, blocked || (hadMatches && matches.isEmpty()));
    }

    static void openResolved(Context context, Map<String, ResolveInfo> matches, Consumer<String> feedback) {
        if (!WakeService.canHearCommand(context)) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return;
        }
        PackageManager manager = context.getPackageManager();
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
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
            if (!canLaunch(context, name, feedback)) return;
            Intent intent = launcher.setClassName(name, result.activityInfo.name);
            feedback.accept(context.getString(launch(context, intent) ? R.string.opened : R.string.app_missing));
        }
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

package vn.jovi.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.net.Uri;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class AppPolicy {
    private static final Set<String> FINANCIAL_PACKAGES = new HashSet<>(Arrays.asList(
            "com.vietcombank.vcbmobile", "com.vnpay.vcb", "com.vcb",
            "com.mbmobile", "com.vietinbank.ipay", "com.vnpay.bidv",
            "com.techcombank.bb.app", "vn.com.techcombank.bb.app", "com.vnpay.agribank3g",
            "mobile.acb.com.vn", "vn.com.vpbank.vpbankonline", "com.tpb.mb.gprsandroid",
            "vn.com.momo.platform", "vn.com.vng.zalopay", "com.mservice.momotransfer",
            "com.shopeepay.vn", "com.paypal.android.p2pmobile", "com.revolut.revolut",
            "com.google.android.apps.walletnfcrel", "com.samsung.android.spay",
            "com.binance.dev", "com.coinbase.android", "io.metamask"));
    private static final Set<String> RESTRICTED_CONTROL_PACKAGES = new HashSet<>(Arrays.asList(
            "android", "com.android.vending", "com.sec.android.app.samsungapps", "com.huawei.appmarket"));
    private static final String BLOCKED_APPS = "blocked_apps";
    private static final Pattern FINANCIAL_NAME = Pattern.compile(
            "\\b(?:bank(?:ing|s|app|mobile)?|mobilebank(?:ing)?|ngan hang|finance|financial|tai chinh|wallet|vi dien tu|"
                    + "chung khoan|securities|credit union|crypto(?:currency)?|vietcombank|vietinbank|"
                    + "bidv|agribank|techcombank|vpbank|tpbank|sacombank|hdbank|mb bank|"
                    + "vib|myvib|acb one|ocb omni|seabank|eximbank|nam a bank|ncb izi|"
                    + "momo|zalopay|shopeepay|vnpay|viettel money|paypal|revolut|binance|coinbase)\\b");
    private static final Pattern SYSTEM_CONTROL_NAME = Pattern.compile(
            "\\b(?:settings|security|securitycenter|installer|packageinstaller|permissioncontroller|launcher[0-9]*|"
                    + "permission controller|devicepolicy|device policy|systemui|system ui|cai dat|bao mat|trinh cai dat)\\b");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACES = Pattern.compile("\\s+");

    static String normalizeLabel(String label) {
        return SPACES.matcher(Normalizer.normalize(label, Normalizer.Form.NFC)
                .trim().toLowerCase(Locale.ROOT)).replaceAll(" ");
    }

    static String foldLabel(String label) {
        return MARKS.matcher(Normalizer.normalize(normalizeLabel(label), Normalizer.Form.NFD))
                .replaceAll("").replace('đ', 'd');
    }

    private static boolean isFinancial(PackageManager manager, ApplicationInfo app) {
        String packageName = app.packageName.toLowerCase(Locale.ROOT);
        return FINANCIAL_PACKAGES.contains(packageName)
                || FINANCIAL_NAME.matcher(packageName.replaceAll("[^a-z0-9]+", " ")).find()
                || FINANCIAL_NAME.matcher(foldLabel(app.loadLabel(manager).toString())).find();
    }

    static boolean canLaunch(Context context, String packageName) {
        ApplicationInfo app = applicationInfo(context, packageName);
        return app != null && !isFinancial(context.getPackageManager(), app)
                && !blockedApps(context).contains(packageName);
    }

    static boolean canControl(Context context, String packageName) {
        ApplicationInfo app = applicationInfo(context, packageName);
        if (app == null || packageName.equals(context.getPackageName())
                || RESTRICTED_CONTROL_PACKAGES.contains(packageName)) {
            return false;
        }

        PackageManager manager = context.getPackageManager();
        if (isFinancial(manager, app) || blockedApps(context).contains(packageName)
                || !allowsKnownApp(context, packageName)) return false;
        String packageWords = packageName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ");
        if (SYSTEM_CONTROL_NAME.matcher(packageWords).find()) return false;

        if ((app.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                && SYSTEM_CONTROL_NAME.matcher(foldLabel(app.loadLabel(manager).toString())).find()) {
            return false;
        }

        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(packageName);
        return manager.queryIntentActivities(home, 0).isEmpty();
    }

    static boolean allowsKnownApp(Context context, String packageName) {
        String app = switch (packageName) {
            case "com.facebook.orca" -> "Messenger";
            case "com.zing.zalo" -> "Zalo";
            case "com.whatsapp" -> "WhatsApp";
            case YouTubeSearch.PACKAGE -> "YouTube";
            default -> Arrays.asList(TikTokService.PACKAGES).contains(packageName) ? "TikTok" : null;
        };
        if (app == null && smsIntent().setPackage(packageName).resolveActivity(context.getPackageManager()) != null) {
            app = "SMS";
        }
        return app == null || AppAccess.allows(context, app);
    }

    static Intent smsIntent() {
        return new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"));
    }

    static Set<String> blockedApps(Context context) {
        var saved = context.getSharedPreferences("app_access", Context.MODE_PRIVATE)
                .getStringSet(BLOCKED_APPS, Collections.emptySet());
        return new HashSet<>(saved);
    }

    static void setBlockedApps(Context context, Set<String> packages) {
        context.getSharedPreferences("app_access", Context.MODE_PRIVATE).edit()
                .putStringSet(BLOCKED_APPS, new HashSet<>(packages)).apply();
    }

    private static ApplicationInfo applicationInfo(Context context, String packageName) {
        if (packageName == null || packageName.isEmpty()) return null;
        try {
            return context.getPackageManager().getApplicationInfo(packageName, 0);
        } catch (PackageManager.NameNotFoundException | SecurityException error) {
            return null;
        }
    }
}

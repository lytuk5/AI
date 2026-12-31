package vn.jovi.assistant;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.text.Normalizer;
import java.util.List;
import java.util.HashSet;
import java.util.Arrays;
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
    private static final Pattern FINANCIAL_NAME = Pattern.compile(
            "\\b(?:bank(?:ing|s|app|mobile)?|mobilebank(?:ing)?|ngan hang|finance|financial|tai chinh|wallet|vi dien tu|"
                    + "chung khoan|securities|credit union|crypto(?:currency)?|vietcombank|vietinbank|"
                    + "bidv|agribank|techcombank|vpbank|tpbank|sacombank|hdbank|mb bank|"
                    + "vib|myvib|acb|acbone|ocb|ocbomni|seabank|eximbank|nam a bank|ncb|ncbizi|"
                    + "vcb|vcbdigibank|mbmobile|tcb|tpb|vpb|shb|scb|msb|pvcom|vpneo|cake by vpbank|"
                    + "timo|ubank|tnex|vietqr|woori|shinhan|hsbc|citibank|standard chartered|uob|"
                    + "wells fargo|chase mobile|barclays|monzo|starling bank|n26|santander|natwest|"
                    + "momo|zalopay|shopeepay|vnpay|viettel money|paypal|revolut|binance|coinbase)\\b");
    private static final Pattern SYSTEM_CONTROL_NAME = Pattern.compile(
            "\\b(?:settings|security|securitycenter|installer|packageinstaller|permissioncontroller|launcher[0-9]*|"
                    + "permission controller|devicepolicy|device policy|systemui|system ui|cai dat|bao mat|trinh cai dat)\\b");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACES = Pattern.compile("[\\s\\p{Z}]+");

    static String normalizeLabel(String label) {
        return SPACES.matcher(Normalizer.normalize(label, Normalizer.Form.NFC)
                .trim().toLowerCase(Locale.ROOT)).replaceAll(" ");
    }

    static String foldLabel(String label) {
        return MARKS.matcher(Normalizer.normalize(normalizeLabel(label), Normalizer.Form.NFD))
                .replaceAll("").replace('đ', 'd');
    }

    private static final Pattern PAYMENT_BRAND = Pattern.compile(
            "\\b(?:zalo *pay|shopee *pay|vn *pay|mo *mo|viettel *money|pay *pal|google *wallet|"
                    + "samsung *pay|apple *pay|viet *qr|smart *otp|vcb *digibank|acb *one)\\b");

    static boolean paymentBrand(String words) {
        return PAYMENT_BRAND.matcher(words).find();
    }

    static boolean financialName(String value) {
        if (value == null) return false;
        String label = Normalizer.normalize(foldLabel(Normalizer.normalize(value, Normalizer.Form.NFKC)),
                Normalizer.Form.NFC)
                .replaceAll("\\p{Cf}", "");
        String words = label.replaceAll("[^a-z0-9]+", " ");
        String compact = words.replace(" ", "");
        return FINANCIAL_PACKAGES.contains(label) || FINANCIAL_NAME.matcher(words).find()
                || paymentBrand(words) || compact.contains("bank") || compact.contains("nganhang")
                || label.contains("银行") || label.contains("銀行") || label.contains("은행");
    }

    static boolean financial(PackageManager manager, ApplicationInfo app, List<ResolveInfo> icons) {
        if (financialName(app.packageName) || financialName(app.loadLabel(manager).toString())) return true;
        // An app can use a different name on each launcher icon or alias.
        for (var icon : icons) {
            if (financialName(icon.loadLabel(manager).toString())) return true;
        }
        return false;
    }

    static boolean canLaunch(Context context, String packageName) {
        return approved(context, packageName) != null;
    }

    static boolean canShowAssistant(Context context, String packageName) {
        return context.getPackageName().equals(packageName) || canLaunch(context, packageName);
    }

    static boolean canReadScreen(Context context, String name) {
        return canInteract(context, name) && AppAccess.permitted(context, name, AppAccess.Scope.SCREEN);
    }

    static boolean canReadMessages(Context context, String name) {
        return canInteract(context, name) && AppAccess.permitted(context, name, AppAccess.Scope.MESSAGES);
    }

    static boolean canControl(Context context, String name) {
        return canInteract(context, name) && AppAccess.permitted(context, name, AppAccess.Scope.CONTROL);
    }

    // Sharing to a designated app uses a platform intent, never Accessibility.
    static boolean canInteract(Context context, String packageName) {
        ApplicationInfo app = approved(context, packageName);
        if (app == null || packageName.equals(context.getPackageName())
                || RESTRICTED_CONTROL_PACKAGES.contains(packageName)) {
            return false;
        }

        PackageManager manager = context.getPackageManager();
        String packageWords = packageName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ");
        if (SYSTEM_CONTROL_NAME.matcher(packageWords).find()) return false;

        if ((app.flags & (ApplicationInfo.FLAG_SYSTEM | ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                && SYSTEM_CONTROL_NAME.matcher(foldLabel(app.loadLabel(manager).toString())).find()) {
            return false;
        }

        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setPackage(packageName);
        return manager.queryIntentActivities(home, 0).isEmpty();
    }

    static Intent smsIntent() {
        return new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"));
    }

    // A missing grant is actionable only for a launchable, non-financial app.
    private record LaunchCheck(ApplicationInfo app, int problem) {}

    static int launchProblem(Context context, String packageName) {
        return checkLaunch(context, packageName, true).problem;
    }

    private static ApplicationInfo approved(Context context, String packageName) {
        return checkLaunch(context, packageName, false).app;
    }

    private static LaunchCheck checkLaunch(Context context, String packageName, boolean explain) {
        var blocked = new LaunchCheck(null, R.string.app_policy_blocked);
        if (packageName == null || packageName.isEmpty()) return blocked;
        try {
            PackageManager manager = context.getPackageManager();
            var installed = manager.getPackageInfo(packageName, 0);
            var app = installed.applicationInfo;
            if (app == null || !app.enabled || (app.flags & ApplicationInfo.FLAG_SUSPENDED) != 0
                    || installed.firstInstallTime <= 0 || context.getPackageName().equals(packageName)
                    || "android".equals(packageName)) return blocked;
            boolean allowed = AppAccess.allowed(context, installed);
            if (!allowed && !explain) return blocked;
            var icons = manager.queryIntentActivities(new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER).setPackage(packageName), 0);
            if (financial(manager, app, icons)) return blocked;
            if (!allowed) return new LaunchCheck(null, R.string.app_launch_permission);
            return new LaunchCheck(app, 0);
        } catch (PackageManager.NameNotFoundException missing) {
            return new LaunchCheck(null, R.string.app_missing);
        } catch (SecurityException error) {
            return blocked;
        }
    }
}

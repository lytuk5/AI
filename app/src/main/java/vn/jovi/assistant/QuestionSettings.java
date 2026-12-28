package vn.jovi.assistant;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.function.BooleanSupplier;

/** The online opt-in is scoped to the installed policy and exact lookup provider. */
final class QuestionSettings {
    private static final String PREFS = "jovi_questions";
    private static final String APPROVED = "approved_endpoint_v4";

    // In-flight lookups live in this process. A new grant must never revive old work.
    private static volatile Object grant = new Object();

    private QuestionSettings() {}

    static BooleanSupplier permission(BooleanSupplier enabled) {
        Object original = grant;
        return () -> enabled.getAsBoolean() && original == grant;
    }

    static void invalidate() { grant = new Object(); }

    static boolean matches(boolean accepted, String expected, String approved, int version) {
        return accepted && version == PolicyConsent.VERSION && expected != null && !expected.isBlank()
                && expected.equals(approved);
    }

    static boolean onlineEnabled(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return matches(PolicyConsent.accepted(context), provider(), prefs.getString(APPROVED, ""),
                prefs.getInt("notice_version", 0));
    }

    private static String provider() {
        return BuildConfig.AI_ENDPOINT.isEmpty() ? "public-search-v1" : BuildConfig.AI_ENDPOINT;
    }

    static void approve(Context context, boolean enabled) {
        if (enabled && !PolicyConsent.accepted(context)) return;
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove("approved_endpoint_v3").remove("approved_endpoint")
                .putString(APPROVED, enabled ? provider() : "")
                .putInt("notice_version", PolicyConsent.VERSION)
                .putLong("choice_at_ms", System.currentTimeMillis()).apply();
        invalidate();
    }
}

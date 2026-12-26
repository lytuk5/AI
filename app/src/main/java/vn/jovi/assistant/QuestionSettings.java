package vn.jovi.assistant;

import android.content.Context;

/** Changing the destination requires fresh consent before sending questions. */
final class QuestionSettings {
    private static final String PREFS = "jovi_questions";
    private static final String APPROVED = "approved_endpoint";

    static boolean onlineEnabled(Context context) {
        return provider().equals(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(APPROVED, BuildConfig.AI_ENDPOINT.isEmpty() ? provider() : ""));
    }

    private static String provider() {
        return BuildConfig.AI_ENDPOINT.isEmpty() ? "public-search-v1" : BuildConfig.AI_ENDPOINT;
    }

    static void approve(Context context, boolean enabled) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(APPROVED, enabled ? provider() : "").apply();
    }
}

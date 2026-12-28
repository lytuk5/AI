package vn.jovi.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import java.util.Locale;

enum VoicePack {
    VI("vi-VN", "jovi-voice-vi-v1", "voice-vi-model.zip", "vosk-model-small-vn-0.4"),
    EN("en-US", "jovi-wake-v1", "wake-model.zip", "vosk-model-small-en-us-0.15");

    final String tag, cache, asset, folder;
    VoicePack(String tag, String cache, String asset, String folder) {
        this.tag = tag;
        this.cache = cache;
        this.asset = asset;
        this.folder = folder;
    }

    static VoicePack forTag(String tag) {
        if (tag == null) return null;
        return switch (Locale.forLanguageTag(tag.replace('_', '-')).getLanguage()) {
            case "vi" -> VI;
            case "en" -> EN;
            default -> null;
        };
    }

    static VoicePack selected(Context c) {
        var choice = forTag(c.getSharedPreferences("speech_pack", 0).getString("tag", ""));
        if (choice != null) return choice;
        return forTag(c.getResources().getConfiguration().getLocales().get(0).getLanguage()) == VI ? VI : EN;
    }

    static void choose(Activity a, Runnable update) {
        var prefs = a.getSharedPreferences("speech_pack", 0);
        var saved = forTag(prefs.getString("tag", ""));
        String[] labels = {a.getString(R.string.pack_auto), "Tiếng Việt", "English (US)"};
        new AlertDialog.Builder(a).setTitle(R.string.pack_title)
                .setSingleChoiceItems(labels, saved == null ? 0 : saved == VI ? 1 : 2, (dialog, which) -> {
                    prefs.edit().putString("tag", which == 0 ? "" : which == 1 ? VI.tag : EN.tag).apply();
                    dialog.dismiss();
                    update.run();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }
}

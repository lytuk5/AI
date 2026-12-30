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

    boolean available(Context context) {
        if (!BuildConfig.MINI) return true;
        var dir = new java.io.File(context.getNoBackupFilesDir(), cache);
        // English can reuse an intact Vosk installation after switching from Lite.
        // Vietnamese also needs a verified Zipformer copy in Mini.
        return new java.io.File(dir, "ready").isFile()
                && new java.io.File(dir, folder + "/am/final.mdl").isFile()
                && (this == EN || (new java.io.File(dir, VoiceArchive.MARKER).isFile()
                    && new java.io.File(dir, "vi-asr/encoder-epoch-12-avg-8.int8.onnx").isFile()));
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
        String saved = c.getSharedPreferences("speech_pack", 0).getString("tag", null);
        return preferred(saved, c.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    // An absent preference is a first run. The explicit empty string means follow the UI.
    static VoicePack preferred(String saved, String appLanguage) {
        if (saved == null) return VI;
        var choice = forTag(saved);
        if (choice != null) return choice;
        return forTag(appLanguage) == VI ? VI : EN;
    }

    static void choose(Activity a, Runnable update) {
        var prefs = a.getSharedPreferences("speech_pack", 0);
        var saved = forTag(prefs.getString("tag", VI.tag));
        String[] labels = {a.getString(R.string.pack_auto), "Tiếng Việt", "English (US)"};
        new AlertDialog.Builder(a).setTitle(R.string.pack_title)
                .setSingleChoiceItems(labels, saved == null ? 0 : saved == VI ? 1 : 2, (dialog, which) -> {
                    prefs.edit().putString("tag", which == 0 ? "" : which == 1 ? VI.tag : EN.tag).apply();
                    dialog.dismiss();
                    update.run();
                }).setNegativeButton(android.R.string.cancel, null).show();
    }
}

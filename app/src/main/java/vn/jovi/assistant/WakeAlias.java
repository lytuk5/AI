package vn.jovi.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

final class WakeAlias {
    static final String KEY = "confirmed_wake_alias";
    private static final String SYSTEM_SPEECH = "allow_panel_system_speech_v1";

    static boolean systemSpeechEnabled(Context context) {
        return context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE)
                .getBoolean(SYSTEM_SPEECH, false);
    }
    // Curated names verified against Gr.fst in the pinned English model. Never pass
    // free-form text to Vosk, which silently drops unknown words from phrases.
    private static final Set<String> NAMES = new HashSet<>(Arrays.asList(
            "luna nova bella alexa sofia sophia ruby lily daisy sunny max jarvis alice mia oliver lucy teddy oscar sam echo milo joanna violet nina kiwi maya anna eva honey kiki".split(" ")));
    private static final String[] DEFAULTS = {
            "jovi jovi", "joe vee joe vee", "joe v joe v", "joey joey", "joby joby"
    };
    private final String name;

    WakeAlias(String candidate) {
        String normalized = candidate == null ? "" : candidate.trim().toLowerCase(Locale.ROOT);
        name = NAMES.contains(normalized) ? normalized : "";
    }

    static boolean supports(String name) { return !new WakeAlias(name).name.isEmpty(); }
    static String[] options() {
        return NAMES.stream().sorted().map(name -> Character.toUpperCase(name.charAt(0)) + name.substring(1))
                .toArray(String[]::new);
    }

    static String selected(Context c) {
        String enabled = c.getSharedPreferences("wake_settings", 0).getString(KEY, "");
        return enabled.equals(new WakeAlias(AssistantProfile.name(c)).name) ? enabled : "";
    }

    String grammar() {
        JSONArray phrases = new JSONArray();
        for (String phrase : DEFAULTS) phrases.put(phrase);
        if (!name.isEmpty()) {
            phrases.put("hey " + name).put(name + " " + name).put(name + " oy");
        }
        return phrases.put("[unk]").toString();
    }

    boolean matches(String text) {
        return WakeService.isWakePhrase(text) || (text != null && !name.isEmpty() &&
                (text.equals("hey " + name) || text.equals(name + " " + name) || text.equals(name + " oy")));
    }

    static boolean reliable(double confidence, double duration) {
        return confidence >= 0.80 && confidence <= 1 && duration >= 0.07 && duration <= 1.5;
    }

    static boolean validWord(double previousEnd, double start, double end, double confidence) {
        return start >= 0 && reliable(confidence, end - start)
                && (previousEnd == -1 || (start >= previousEnd && start <= previousEnd + 0.6));
    }

    // Only accept a whole utterance. A partial "hey Luna" can become "hey Luna [unk]".
    boolean detected(JSONObject result) {
        if (result == null) return false;
        String text = result.optString("text", "");
        if (!matches(text)) return false;
        JSONArray details = result.optJSONArray("result");
        String[] tokens = text.split(" ");
        if (details == null || details.length() != tokens.length) return false;
        double total = 0;
        double previous = -1;
        for (int i = 0; i < tokens.length; i++) {
            JSONObject word = details.optJSONObject(i);
            if (word == null || !tokens[i].equals(word.optString("word"))) return false;
            double start = word.optDouble("start"), end = word.optDouble("end");
            double confidence = word.optDouble("conf");
            if (!validWord(previous, start, end, confidence)) return false;
            total += confidence;
            previous = end;
        }
        return total / tokens.length >= 0.88;
    }

    static String strip(Context c, String text) {
        return new WakeAlias(selected(c)).stripPrefix(text);
    }

    String stripPrefix(String text) {
        if (text == null) return "";
        String sep = "[\\s,.!?，:]+";
        String n = name.isEmpty() ? "jovi" : name;
        String pattern = "(?iu)^\\s*(?:jovi" + sep + "jovi|hey" + sep + n + "|" + n +
                sep + "(?:" + n + "|ơi|oy)|jovi" + sep + "ơi)(?:" + sep + "|$)";
        return Pattern.compile(pattern).matcher(text).replaceFirst("");
    }

    static void configure(Activity a) {
        String saved = AssistantProfile.name(a);
        WakeAlias alias = new WakeAlias(saved);
        var content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * a.getResources().getDisplayMetrics().density);
        content.setPadding(pad, pad / 2, pad, pad);
        var info = new TextView(a);
        boolean available = !alias.name.isEmpty();
        if (available) info.setText(a.getString(R.string.alias_examples, saved));
        else if ("jovi".equalsIgnoreCase(saved)) info.setText(R.string.alias_default);
        else info.setText(a.getString(R.string.alias_unknown, saved));
        content.addView(info);
        var opt = new CheckBox(a);
        opt.setFilterTouchesWhenObscured(true);
        opt.setText(R.string.alias_enable);
        opt.setChecked(!selected(a).isEmpty());
        if (available) content.addView(opt);
        opt.setOnCheckedChangeListener((button, checked) -> a.getSharedPreferences("wake_settings", 0)
                .edit().putString(KEY, checked ? alias.name : "").apply());
        var status = new TextView(a);
        status.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);
        status.setText(R.string.alias_instructions);
        var test = new Button(a);
        test.setFilterTouchesWhenObscured(true);
        test.setText(R.string.alias_try);
        content.addView(test);
        content.addView(status);
        var systemSpeech = new CheckBox(a);
        systemSpeech.setFilterTouchesWhenObscured(true);
        systemSpeech.setText(R.string.wake_panel_system_speech);
        systemSpeech.setChecked(systemSpeechEnabled(a));
        systemSpeech.setOnCheckedChangeListener((button, checked) -> {
            a.getSharedPreferences("wake_settings", Context.MODE_PRIVATE).edit()
                    .putBoolean(SYSTEM_SPEECH, checked).apply();
            if (!checked) TikTokService.dismissWakePanel();
        });
        content.addView(systemSpeech);
        var scroll = new ScrollView(a);
        scroll.addView(content);
        var dialog = new AlertDialog.Builder(a).setTitle(R.string.alias_title).setView(scroll)
                .setPositiveButton(android.R.string.ok, null).create();
        var speech = SpeechPace.controls(a, content);
        OfflineVoiceInput[] trial = new OfflineVoiceInput[1];
        test.setOnClickListener(v -> {
            if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                status.setText(R.string.permission_hint);
                return;
            }
            if (VoiceInput.inUse() || WakeService.offlineInUse() || trial[0] != null) {
                status.setText(R.string.voice_busy);
                return;
            }
            speech.stop();
            test.setEnabled(false);
            opt.setEnabled(false);
            status.setText(R.string.alias_loading);
            java.util.function.Consumer<String> done = message -> {
                trial[0] = null;
                status.setText(message);
                test.setEnabled(true);
                opt.setEnabled(true);
            };
            trial[0] = new OfflineVoiceInput(a, new Handler(Looper.getMainLooper()), VoicePack.EN, false,
                    () -> status.setText(R.string.alias_now), null,
                    phrase -> done.accept(a.getString(WakeService.isWakePhrase(phrase)
                            ? R.string.alias_default_ok : R.string.alias_ok)), done, alias);
            trial[0].start();
        });
        dialog.setOnDismissListener(d -> {
            if (trial[0] != null) trial[0].cancel();
            speech.destroy();
        });
        dialog.show();
        // A dialog owns focus while visible. Abort tests on Home, lock or any overlay.
        scroll.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
            if (focused) return;
            speech.stop();
            if (trial[0] != null) {
                trial[0].cancel();
                trial[0] = null;
                test.setEnabled(true);
                opt.setEnabled(true);
                status.setText(R.string.alias_instructions);
            }
        });
    }
}

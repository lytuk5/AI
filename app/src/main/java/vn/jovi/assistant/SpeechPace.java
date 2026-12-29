package vn.jovi.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.Voice;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

final class SpeechPace {
    private static final String KEY = "speech_pace";
    private static final String RATE = "rate_percent";
    private static final String HAPTIC = "haptic_ready";
    private static final int[] LABELS = {R.string.pace_slow, R.string.pace_normal, R.string.pace_fast};
    private static final int[] PRESETS = {82, 100, 118};
    private static final int MIN_RATE = 60, MAX_RATE = 160;

    private static SharedPreferences settings(Context c) {
        return c.getSharedPreferences(KEY, Context.MODE_PRIVATE);
    }

    // Older installations stored the radio button index, not a percentage.
    static int ratePercent(int preset, int custom) {
        if (custom == 0) return preset >= 0 && preset < PRESETS.length ? PRESETS[preset] : 100;
        return Math.max(MIN_RATE, Math.min(MAX_RATE, custom));
    }

    static int rate(Context c) {
        var prefs = settings(c);
        return ratePercent(prefs.getInt(KEY, 1), prefs.getInt(RATE, 0));
    }

    static long timeoutMillis(boolean preview, int percent) {
        // A sample is one short sentence. Long replies need extra time at slower rates.
        if (preview) return 15_000L;
        return Math.max(30_000L, 3_000_000L / ratePercent(1, percent));
    }

    private static int volume(Context c) {
        return Math.max(0, Math.min(100, settings(c).getInt("volume", 100)));
    }

    static void listening(View view) {
        if (view != null && view.isAttachedToWindow() && view.isShown()
                && settings(view.getContext()).getBoolean(HAPTIC, false)) {
            // Respect the device setting and avoid feeding a tone back into the mic.
            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK);
        }
    }

    // The caller already selected the first voice that the engine accepted.
    static void apply(Context c, TextToSpeech tts) {
        tts.setSpeechRate(rate(c) / 100f);
        tts.setPitch(Math.max(70, Math.min(140, settings(c).getInt("pitch", 100))) / 100f);
    }

    static Bundle parameters(Context c) {
        var params = new Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, volume(c) / 100f);
        return params;
    }

    private static Locale locale(Context c) {
        var locale = c.getResources().getConfiguration().getLocales().get(0);
        return switch (locale.getLanguage()) {
            case "vi", "en" -> locale;
            default -> Locale.US;
        };
    }

    private static String voiceKey(Context c) {
        return "voice_" + locale(c).getLanguage();
    }

    static boolean eligible(String language, Locale locale, String name, boolean network, boolean missing) {
        return !network && !missing && locale != null && language.equals(locale.getLanguage())
                && name != null && !name.trim().isEmpty();
    }

    static int priority(String preferred, String name, String country, String region) {
        if (name.equals(preferred)) return 0;
        return !country.isEmpty() && country.equals(region) ? 1 : 2;
    }

    static List<Voice> installed(Context c, TextToSpeech tts) {
        var result = new ArrayList<Voice>();
        var locale = locale(c);
        String selected = settings(c).getString(voiceKey(c), "");
        try {
            var all = tts.getVoices();
            if (all == null) return result;
            for (var voice : all) {
                if (voice == null) continue;
                var features = voice.getFeatures();
                if (eligible(locale.getLanguage(), voice.getLocale(), voice.getName(),
                        voice.isNetworkConnectionRequired(), features != null &&
                                features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) {
                    result.add(voice);
                }
            }
            result.sort(Comparator.comparingInt((Voice v) -> priority(selected, v.getName(),
                            locale.getCountry(), v.getLocale().getCountry()))
                    .thenComparing(Comparator.comparingInt(Voice::getQuality).reversed())
                    .thenComparingInt(Voice::getLatency).thenComparing(Voice::getName));
        } catch (RuntimeException unavailable) {
            // The user can disable or replace the speech engine while Jovi is running.
            return Collections.emptyList();
        }
        return result;
    }

    static List<Voice> voices(Context c, TextToSpeech tts) {
        // A muted answer must not hold the microphone until silent synthesis completes.
        return volume(c) == 0 ? Collections.emptyList() : installed(c, tts);
    }

    static void add(Context c, LinearLayout parent) {
        RadioGroup group = new RadioGroup(c);
        group.setOrientation(LinearLayout.HORIZONTAL);
        int initial = rate(c);
        var bar = slider(c, parent, R.string.speech_rate_percent, MIN_RATE, MAX_RATE, initial, value -> {
            settings(c).edit().putInt(RATE, value).apply();
            group.clearCheck();
            for (int i = 0; i < PRESETS.length; i++) {
                if (value == PRESETS[i]) group.check(group.getChildAt(i).getId());
            }
        });
        for (int i = 0; i < PRESETS.length; i++) {
            int index = i;
            var option = new RadioButton(c);
            option.setId(View.generateViewId());
            option.setText(LABELS[i]);
            option.setMinHeight(Math.round(48 * c.getResources().getDisplayMetrics().density));
            group.addView(option, new RadioGroup.LayoutParams(0, -2, 1));
            if (PRESETS[i] == initial) group.check(option.getId());
            option.setOnClickListener(v -> {
                settings(c).edit().putInt(KEY, index).remove(RATE).apply();
                bar.setProgress(PRESETS[index]);
            });
        }
        parent.addView(group);
    }

    private static SeekBar slider(Context c, LinearLayout parent, int label, int min, int max,
                                  int initial, IntConsumer changed) {
        var title = new TextView(c);
        var bar = new SeekBar(c);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(initial);
        bar.setMinimumHeight(Math.round(48 * c.getResources().getDisplayMetrics().density));
        title.setText(c.getString(label, bar.getProgress()));
        bar.setContentDescription(title.getText());
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar v, int value, boolean user) {
                title.setText(c.getString(label, value));
                bar.setContentDescription(title.getText());
                if (user) changed.accept(value);
            }
            public void onStartTrackingTouch(SeekBar v) {}
            public void onStopTrackingTouch(SeekBar v) {}
        });
        parent.addView(title);
        parent.addView(bar);
        return bar;
    }

    private static String voiceLabel(Voice v) {
        return v.getLocale().toLanguageTag() + " · " + v.getName();
    }

    private static void describeVoice(Context c, TextView summary, List<Voice> choices) {
        if (choices.isEmpty()) {
            summary.setText(R.string.alias_no_voice);
            return;
        }
        String selected = settings(c).getString(voiceKey(c), "");
        Voice first = choices.get(0);
        int label = selected.isEmpty() ? R.string.speech_automatic_voice :
                selected.equals(first.getName()) ? R.string.speech_chosen_voice : R.string.speech_fallback_voice;
        summary.setText(c.getString(label, voiceLabel(first)));
    }

    static SpokenFeedback controls(Activity a, LinearLayout parent) {
        var prefs = settings(a);
        var haptic = new CheckBox(a);
        haptic.setText(R.string.speech_ready_haptic);
        haptic.setChecked(prefs.getBoolean(HAPTIC, false));
        haptic.setOnCheckedChangeListener((button, checked) -> {
            prefs.edit().putBoolean(HAPTIC, checked).apply();
            if (checked) listening(button);
        });
        parent.addView(haptic);
        add(a, parent);
        slider(a, parent, R.string.alias_pitch, 70, 140, prefs.getInt("pitch", 100),
                value -> prefs.edit().putInt("pitch", value).apply());
        slider(a, parent, R.string.alias_volume, 0, 100, volume(a),
                value -> prefs.edit().putInt("volume", value).apply());
        var summary = new TextView(a);
        summary.setText(R.string.speech_loading);
        summary.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var choose = new Button(a);
        choose.setText(R.string.alias_choose);
        var sample = new Button(a);
        sample.setText(R.string.alias_sample);
        parent.addView(summary);
        parent.addView(choose);
        parent.addView(sample);
        var preview = new SpokenFeedback(a);
        preview.whenInitialized(() -> describeVoice(a, summary, preview.availableVoices()));
        String key = voiceKey(a);
        choose.setOnClickListener(v -> {
            var voices = preview.availableVoices();
            describeVoice(a, summary, voices);
            if (voices.isEmpty()) {
                Toast.makeText(a, R.string.alias_no_voice, Toast.LENGTH_LONG).show();
                return;
            }
            // Keep the menu stable when the preferred voice changes.
            voices.sort(Comparator.comparing(SpeechPace::voiceLabel));
            String[] labels = new String[voices.size() + 1];
            labels[0] = a.getString(R.string.alias_auto);
            String saved = prefs.getString(key, "");
            int selected = 0;
            for (int i = 0; i < voices.size(); i++) {
                Voice voice = voices.get(i);
                labels[i + 1] = voiceLabel(voice);
                if (voice.getName().equals(saved)) selected = i + 1;
            }
            new AlertDialog.Builder(a).setTitle(R.string.alias_choose)
                    .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                        prefs.edit().putString(key, which == 0 ? "" : voices.get(which - 1).getName()).apply();
                        describeVoice(a, summary, preview.availableVoices());
                        dialog.dismiss();
                    }).setNegativeButton(android.R.string.cancel, null).show();
        });
        sample.setOnClickListener(v -> {
            if (VoiceInput.inUse() || WakeService.offlineInUse()) {
                Toast.makeText(a, R.string.voice_busy, Toast.LENGTH_SHORT).show();
            } else if (volume(a) == 0) {
                Toast.makeText(a, R.string.speech_muted, Toast.LENGTH_LONG).show();
            } else if (preview.availableVoices().isEmpty()) {
                summary.setText(R.string.alias_no_voice);
            } else {
                preview.say(a.getString(R.string.alias_demo), null);
            }
        });
        return preview;
    }
}

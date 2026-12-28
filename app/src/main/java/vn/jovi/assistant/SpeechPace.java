package vn.jovi.assistant;

import android.content.Context;
import android.speech.tts.TextToSpeech;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;

final class SpeechPace {
    private static final String KEY = "speech_pace";
    private static final int[] LABELS = {R.string.pace_slow, R.string.pace_normal, R.string.pace_fast};
    private static final float[] RATES = {0.82f, 1f, 1.18f};

    private static int selected(Context c) {
        int i = c.getSharedPreferences(KEY, 0).getInt(KEY, 1);
        return i >= 0 && i < RATES.length ? i : 1;
    }

    static void apply(Context c, TextToSpeech tts) {
        var prefs = c.getSharedPreferences(KEY, 0);
        String language = language(c);
        String selectedVoice = prefs.getString("voice_" + language, "");
        if (!selectedVoice.isEmpty()) {
            for (var voice : voices(c, tts)) {
                if (voice.getName().equals(selectedVoice)) {
                    tts.setVoice(voice);
                    break;
                }
            }
        }
        tts.setSpeechRate(RATES[selected(c)]);
        tts.setPitch(prefs.getInt("pitch", 100) / 100f);
    }

    static void add(Context c, LinearLayout settings) {
        RadioGroup group = new RadioGroup(c);
        group.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < RATES.length; i++) {
            int index = i;
            RadioButton option = new RadioButton(c);
            option.setId(android.view.View.generateViewId());
            option.setText(LABELS[i]);
            option.setMinHeight(Math.round(48 * c.getResources().getDisplayMetrics().density));
            group.addView(option, new RadioGroup.LayoutParams(0, -2, 1));
            if (i == selected(c)) group.check(option.getId());
            option.setOnClickListener(v -> c.getSharedPreferences(KEY, 0).edit().putInt(KEY, index).apply());
        }
        settings.addView(group);
    }

    static android.os.Bundle parameters(Context c) {
        var params = new android.os.Bundle();
        params.putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME,
                c.getSharedPreferences(KEY, 0).getInt("volume", 100) / 100f);
        return params;
    }

    private static String language(Context c) {
        String language = c.getResources().getConfiguration().getLocales().get(0).getLanguage();
        return "vi".equals(language) ? "vi" : "en";
    }

    static java.util.List<android.speech.tts.Voice> voices(Context c, TextToSpeech tts) {
        var result = new java.util.ArrayList<android.speech.tts.Voice>();
        var voices = tts.getVoices();
        if (voices == null) return result;
        for (var voice : voices) {
            if (!voice.isNetworkConnectionRequired() && language(c).equals(voice.getLocale().getLanguage())
                    && (voice.getFeatures() == null ||
                        !voice.getFeatures().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED))) {
                result.add(voice);
            }
        }
        result.sort(java.util.Comparator.comparing(android.speech.tts.Voice::getName));
        return result;
    }

    private static void slider(Context c, LinearLayout parent, String key, int label, int min, int max) {
        var prefs = c.getSharedPreferences(KEY, 0);
        var title = new android.widget.TextView(c);
        var bar = new android.widget.SeekBar(c);
        bar.setMin(min);
        bar.setMax(max);
        bar.setProgress(prefs.getInt(key, 100));
        title.setText(c.getString(label, bar.getProgress()));
        bar.setContentDescription(title.getText());
        bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar v, int value, boolean user) {
                title.setText(c.getString(label, value));
                bar.setContentDescription(title.getText());
                if (user) prefs.edit().putInt(key, value).apply();
            }
            public void onStartTrackingTouch(android.widget.SeekBar v) {}
            public void onStopTrackingTouch(android.widget.SeekBar v) {}
        });
        parent.addView(title);
        parent.addView(bar);
    }

    static SpokenFeedback controls(android.app.Activity a, LinearLayout parent) {
        var preview = new SpokenFeedback(a);
        var label = new android.widget.TextView(a);
        label.setText(R.string.alias_speed);
        parent.addView(label);
        add(a, parent);
        slider(a, parent, "pitch", R.string.alias_pitch, 70, 140);
        slider(a, parent, "volume", R.string.alias_volume, 0, 100);
        var choose = new android.widget.Button(a);
        choose.setText(R.string.alias_choose);
        var sample = new android.widget.Button(a);
        sample.setText(R.string.alias_sample);
        parent.addView(choose);
        parent.addView(sample);
        var prefs = a.getSharedPreferences(KEY, 0);
        String key = "voice_" + language(a);
        choose.setOnClickListener(v -> {
            var voices = preview.availableVoices();
            if (voices.isEmpty()) {
                android.widget.Toast.makeText(a, R.string.alias_no_voice, android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            String[] labels = new String[voices.size() + 1];
            labels[0] = a.getString(R.string.alias_auto);
            int selected = 0;
            for (int i = 0; i < voices.size(); i++) {
                String name = voices.get(i).getName();
                labels[i + 1] = name;
                if (name.equals(prefs.getString(key, ""))) selected = i + 1;
            }
            new android.app.AlertDialog.Builder(a).setTitle(R.string.alias_choose)
                    .setSingleChoiceItems(labels, selected, (dialog, which) -> {
                        prefs.edit().putString(key, which == 0 ? "" : labels[which]).apply();
                        dialog.dismiss();
                    }).setNegativeButton(android.R.string.cancel, null).show();
        });
        sample.setOnClickListener(v -> {
            if (VoiceInput.inUse() || WakeService.offlineInUse()) {
                android.widget.Toast.makeText(a, R.string.voice_busy, android.widget.Toast.LENGTH_SHORT).show();
            } else if (preview.availableVoices().isEmpty()) {
                android.widget.Toast.makeText(a, R.string.alias_no_voice, android.widget.Toast.LENGTH_LONG).show();
            } else {
                preview.say(a.getString(R.string.alias_demo), null);
            }
        });
        return preview;
    }
}

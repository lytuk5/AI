package vn.jovi.assistant;

import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.ComponentActivity;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import java.util.Map;
import java.util.TreeMap;

import static vn.jovi.assistant.SpeechCorrectionRules.ENABLED;
import static vn.jovi.assistant.SpeechCorrectionRules.LIMIT;
import static vn.jovi.assistant.SpeechCorrectionRules.Topic;

/** Explicit on-device corrections, independent of chat history and voice recordings. */
final class SpeechCorrections {
    private SpeechCorrections() {}

    private static SharedPreferences store(Context context) {
        return context.getSharedPreferences("speech_corrections", Context.MODE_PRIVATE);
    }

    private static boolean vi(Context context) {
        return "vi".equals(context.getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    // Call only for a final, first-turn microphone result while the device is unlocked.
    static String resolve(Context context, String heard) {
        Map<String, ?> prefs = store(context).getAll();
        if (!Boolean.TRUE.equals(prefs.get(ENABLED)) || !WakeService.canHearCommand(context)) return heard;
        return SpeechCorrectionRules.resolve(prefs, heard, vi(context));
    }

    private static boolean reviewAllowed(Context context) {
        // Never let a review dialog change the settings behind PrivateGate.
        return !context.getSharedPreferences("protected_settings", Context.MODE_PRIVATE)
                .getBoolean("protected_settings", false) && WakeService.canHearCommand(context);
    }

    static View review(Context context, EditText editor, String initial) {
        Map<String, ?> prefs = store(context).getAll();
        if (!Boolean.TRUE.equals(prefs.get(ENABLED)) || SpeechCorrectionRules.key(initial) == null) return editor;
        Topic saved = SpeechCorrectionRules.lookup(prefs, initial);
        boolean canLearn = reviewAllowed(context);
        if (!canLearn && saved == null) return editor;
        LinearLayout box = column(context);
        box.addView(editor);
        if (saved != null) {
            // Preserve even a low-confidence transcript until the user explicitly picks the saved question.
            String replacement = saved.command(vi(context));
            Button use = button(context, context.getString(R.string.correction_original, replacement));
            use.setOnClickListener(v -> {
                editor.setText(replacement);
                editor.setSelection(replacement.length());
            });
            box.addView(use);
        }
        if (!canLearn) return box;
        CheckBox remember = new CheckBox(context);
        remember.setSaveEnabled(false);
        remember.setFilterTouchesWhenObscured(true);
        remember.setVisibility(View.GONE);
        box.addView(remember);
        editor.setTag(remember);
        editor.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable text) {
                // Consent covers one exact edit. A later edit must be opted in again.
                remember.setChecked(false);
                Topic topic = SpeechCorrectionRules.change(initial, text.toString());
                boolean eligible = topic != null && topic != saved;
                if (eligible) remember.setText(context.getString(R.string.correction_remember,
                        topic.command(vi(context))));
                remember.setVisibility(eligible ? View.VISIBLE : View.GONE);
            }
        });
        return box;
    }

    static void rememberReview(Context context, EditText editor, String initial, String submitted) {
        if (!(editor.getTag() instanceof CheckBox remember) || !remember.isChecked()
                || !remember.isShown() || !reviewAllowed(context)
                || !editor.getText().toString().trim().equals(submitted)) return;
        Topic topic = SpeechCorrectionRules.change(initial, submitted);
        if (topic == null) return;
        String key = SpeechCorrectionRules.key(initial);
        SharedPreferences prefs = store(context);
        Map<String, ?> values = prefs.getAll();
        if (!Boolean.TRUE.equals(values.get(ENABLED))) return;
        if (!SpeechCorrectionRules.canSave(values, key)) {
            Toast.makeText(context, R.string.correction_full, Toast.LENGTH_SHORT).show();
            return;
        }
        prefs.edit().putString(key, topic.name()).apply();
        Toast.makeText(context, R.string.correction_saved, Toast.LENGTH_SHORT).show();
    }

    static void addSettings(ComponentActivity owner, LinearLayout settings) {
        Button open = button(owner, owner.getString(R.string.correction_title));
        settings.addView(open, new LinearLayout.LayoutParams(-1, -2));
        open.setOnClickListener(v -> {
            if (settings.isShown() && owner.hasWindowFocus() && active(owner)) new Manager(owner).open();
        });
    }

    private static boolean active(ComponentActivity owner) {
        return !owner.isFinishing() && !owner.isDestroyed()
                && owner.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)
                && WakeService.canHearCommand(owner);
    }

    private static int dp(Context context, int amount) {
        return Math.round(context.getResources().getDisplayMetrics().density * amount);
    }

    private static LinearLayout column(Context context) {
        LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (android.os.Build.VERSION.SDK_INT >= 30) column.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        return column;
    }

    private static ScrollView scroll(LinearLayout column) {
        ScrollView scroll = new ScrollView(column.getContext());
        int side = dp(column.getContext(), 20);
        scroll.setPaddingRelative(side, side / 2, side, 0);
        scroll.addView(column);
        return scroll;
    }

    private static Button button(Context context, String label) {
        Button button = new Button(context);
        button.setAllCaps(false);
        button.setText(label);
        button.setMinHeight(dp(context, 48));
        button.setFilterTouchesWhenObscured(true);
        return button;
    }

    private static TextView note(LinearLayout box, String text) {
        TextView label = new TextView(box.getContext());
        label.setText(text);
        label.setTextSize(15);
        label.setPadding(0, 0, 0, dp(box.getContext(), 8));
        box.addView(label);
        return label;
    }

    /** A management dialog cannot outlive the private settings session. */
    private static final class Manager implements DefaultLifecycleObserver {
        private final ComponentActivity owner;
        private final SharedPreferences prefs;
        private final LinearLayout rows;
        private final CheckBox toggle;
        private AlertDialog panel;
        private AlertDialog child;

        Manager(ComponentActivity owner) {
            this.owner = owner;
            prefs = store(owner);
            rows = column(owner);
            toggle = new CheckBox(owner);
        }

        void open() {
            LinearLayout box = column(owner);
            toggle.setText(R.string.correction_enable);
            toggle.setChecked(Boolean.TRUE.equals(prefs.getAll().get(ENABLED)));
            toggle.setSaveEnabled(false);
            toggle.setFilterTouchesWhenObscured(true);
            toggle.setOnClickListener(v -> {
                if (!active(owner)) { panel.dismiss(); return; }
                prefs.edit().putBoolean(ENABLED, toggle.isChecked()).apply();
                refresh();
            });
            box.addView(toggle);
            note(box, owner.getString(R.string.correction_info, LIMIT));
            note(box, owner.getString(R.string.correction_how));
            box.addView(rows);
            refresh();
            panel = new AlertDialog.Builder(owner).setTitle(R.string.correction_title)
                    .setView(scroll(box)).setPositiveButton(android.R.string.ok, null).create();
            panel.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            panel.setOnDismissListener(d -> {
                if (child != null) child.dismiss();
                owner.getLifecycle().removeObserver(this);
                WakeService.resumeWake();
            });
            panel.show();
            WakeService.pauseForCommand();
            owner.getLifecycle().addObserver(this);
        }

        @Override public void onStop(LifecycleOwner source) {
            if (child != null) child.dismiss();
            panel.dismiss();
        }

        private void refresh() {
            rows.removeAllViews();
            Map<String, ?> all = prefs.getAll();
            boolean enabled = Boolean.TRUE.equals(all.get(ENABLED));
            int count = all.size() - (all.containsKey(ENABLED) ? 1 : 0);
            if (enabled) {
                Button add = button(owner, owner.getString(R.string.correction_add));
                add.setOnClickListener(v -> edit(null, null));
                add.setEnabled(count < LIMIT);
                rows.addView(add);
            }
            if (count == 0) {
                note(rows, owner.getString(R.string.correction_empty));
                return;
            }
            note(rows, owner.getString(R.string.correction_count, count, LIMIT));
            Button clear = button(owner, owner.getString(R.string.correction_clear));
            clear.setOnClickListener(v -> forgetAll());
            rows.addView(clear);
            // Pausing keeps the list available for review and deletion.
            for (var entry : new TreeMap<>(all).entrySet()) {
                String source = entry.getKey();
                if (!source.equals(SpeechCorrectionRules.key(source))) continue;
                for (Topic topic : Topic.values()) {
                    if (!topic.name().equals(entry.getValue())) continue;
                    Button row = button(owner, owner.getString(R.string.correction_pair,
                            source, topic.command(vi(owner))));
                    row.setOnClickListener(v -> edit(source, topic));
                    rows.addView(row);
                }
            }
        }

        private AlertDialog show(AlertDialog.Builder builder) {
            AlertDialog dialog = builder.create();
            child = dialog;
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dialog.setOnDismissListener(d -> { if (child == d) child = null; });
            dialog.show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
            return dialog;
        }

        private boolean current(AlertDialog dialog) {
            return child == dialog && dialog.isShowing() && panel.isShowing() && active(owner)
                    && dialog.getWindow().getDecorView().hasWindowFocus();
        }

        private void forgetAll() {
            if (!active(owner) || child != null) return;
            AlertDialog dialog = show(new AlertDialog.Builder(owner).setMessage(R.string.correction_clear_confirm)
                    .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.correction_clear, null));
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                if (!current(dialog)) return;
                prefs.edit().clear().putBoolean(ENABLED, toggle.isChecked()).apply();
                dialog.dismiss();
                refresh();
            });
        }

        private void edit(String original, Topic previous) {
            if (!active(owner) || child != null) return;
            boolean enabled = toggle.isChecked();
            LinearLayout box = column(owner);
            TextView label = note(box, owner.getString(R.string.correction_heard));
            EditText heard = new EditText(owner);
            heard.setId(View.generateViewId());
            label.setLabelFor(heard.getId());
            heard.setSingleLine();
            heard.setSaveEnabled(false);
            heard.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            heard.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            heard.setHint(R.string.correction_example);
            heard.setFilterTouchesWhenObscured(true);
            heard.setEnabled(enabled);
            if (original != null) heard.setText(original);
            box.addView(heard);
            TextView target = note(box, owner.getString(R.string.correction_instead));
            RadioGroup choices = new RadioGroup(owner);
            for (Topic topic : Topic.values()) {
                RadioButton choice = new RadioButton(owner);
                choice.setId(View.generateViewId());
                choice.setTag(topic);
                choice.setText(topic.command(vi(owner)));
                choice.setFilterTouchesWhenObscured(true);
                choice.setEnabled(enabled);
                choices.addView(choice);
                if (topic == previous) choices.check(choice.getId());
            }
            box.addView(choices);
            choices.setOnCheckedChangeListener((group, id) -> target.setError(null));
            var builder = new AlertDialog.Builder(owner)
                    .setTitle(original == null ? R.string.correction_add : R.string.correction_edit)
                    .setView(scroll(box)).setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.correction_save, null);
            if (original != null) builder.setNeutralButton(R.string.correction_forget, null);
            AlertDialog dialog = show(builder);
            if (original != null) {
                Button forget = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
                forget.setFilterTouchesWhenObscured(true);
                forget.setOnClickListener(v -> {
                    if (!current(dialog)) return;
                    prefs.edit().remove(original).apply();
                    dialog.dismiss();
                    refresh();
                });
            }
            Button save = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            save.setEnabled(enabled);
            save.setOnClickListener(v -> {
                if (!current(dialog)) return;
                String key = SpeechCorrectionRules.key(heard.getText().toString());
                View choice = choices.findViewById(choices.getCheckedRadioButtonId());
                if (key == null) {
                    heard.setError(owner.getString(R.string.correction_invalid));
                    heard.requestFocus();
                    return;
                }
                if (choice == null) {
                    target.setError(owner.getString(R.string.correction_pick));
                    return;
                }
                Topic topic = (Topic) choice.getTag();
                if (key.equals(CommandParser.command(topic.command(vi(owner))))) {
                    heard.setError(owner.getString(R.string.correction_same));
                    return;
                }
                if (!key.equals(original) && prefs.contains(key)) {
                    heard.setError(owner.getString(R.string.correction_exists));
                    return;
                }
                Map<String, ?> all = prefs.getAll();
                if (!SpeechCorrectionRules.canSave(all, original == null ? key : original)) {
                    heard.setError(owner.getString(R.string.correction_full));
                    return;
                }
                var change = prefs.edit();
                if (original != null) change.remove(original);
                change.putString(key, topic.name()).apply();
                dialog.dismiss();
                refresh();
            });
        }
    }
}

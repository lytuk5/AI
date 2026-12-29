package vn.jovi.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;

import java.util.ArrayList;
import java.util.List;

/** Local editor. Opening a template never grants permission or executes a step. */
public final class AutomationActivity extends Activity {
    private CheckBox battery, volume, light, route;
    private SeekBar level, brightness;
    private Button template, media, review;
    private Button favorite;
    private static final String PINNED = "favorite_id";
    private TextView status;
    private EditText place;
    private LinearLayout page;
    private String[] templates, operations;
    private int selected, transport;
    private SharedPreferences prefs;
    private AlertDialog prompt;
    private final Runnable expire = () -> {
        if (prompt != null) {
            prompt.dismiss();
            status.setText(R.string.routine_expired);
        }
    };

    public static boolean handles(String phrase) { return AutomationPlan.select(phrase) >= 0; }

    public static int open(Context context, String phrase) {
        if (!WakeService.canHearCommand(context)) return R.string.wake_unlock;
        Intent intent = new Intent(context, AutomationActivity.class)
                .putExtra("preset", AutomationPlan.select(phrase));
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
            return R.string.automation_review_hint;
        } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
            return R.string.device_unavailable;
        }
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private <T extends TextView> T add(T view, int label) {
        if (label != 0) view.setText(label);
        view.setTextColor(0xff153932);
        view.setTextSize(16);
        view.setSaveEnabled(false);
        view.setMinHeight(dp(48));
        view.setGravity(android.view.Gravity.CENTER_VERTICAL);
        page.addView(view, -1, -2);
        return view;
    }

    private Button button(int label, View.OnClickListener click) {
        Button b = add(new Button(this), label);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        b.setFilterTouchesWhenObscured(true);
        b.setGravity(android.view.Gravity.CENTER);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(0xffdceee8);
        b.setBackground(bg);
        b.setPadding(dp(12), dp(10), dp(12), dp(10));
        ((LinearLayout.LayoutParams)b.getLayoutParams()).setMargins(0,dp(6),0,dp(6));
        return b;
    }

    private SeekBar slider(int min, int label) {
        SeekBar bar = new SeekBar(this);
        bar.setMax(100);
        bar.setMin(min);
        bar.setContentDescription(getString(label));
        page.addView(bar, -1, dp(48));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar bar, int progress, boolean user) { if (user) refresh(); }
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
        });
        return bar;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!PolicyConsent.accepted(this)) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prefs = getSharedPreferences("automations", MODE_PRIVATE);
        templates = getResources().getStringArray(R.array.automation_templates);
        operations = getResources().getStringArray(R.array.automation_operations);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xfff4f8f6);
        if (android.os.Build.VERSION.SDK_INT >= 30) scroll.setOnApplyWindowInsetsListener((v, insets) -> {
            var bars = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime());
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(22), dp(18), dp(22), dp(22));
        scroll.addView(page, -1, -2);
        setContentView(scroll);
        add(new TextView(this), R.string.automation_title).setTextSize(27);
        add(new TextView(this), R.string.automation_intro).setTextSize(14);
        template = button(0, v -> new AlertDialog.Builder(this).setTitle(R.string.automation_select)
                .setItems(templates, (d, i) -> { if (selected != i) load(i, null); }).show());
        favorite = button(0, v -> chooseFavorite());
        add(new TextView(this), R.string.favorite_hint).setTextSize(14);
        battery = add(new CheckBox(this), R.string.automation_battery);
        volume = add(new CheckBox(this), 0);
        level = slider(0, R.string.routine_slider);
        light = add(new CheckBox(this), 0);
        brightness = slider(5, R.string.automation_brightness);
        media = button(0, v -> new AlertDialog.Builder(this).setTitle(R.string.automation_media)
                .setItems(operations, (d, i) -> { transport = i; refresh(); }).show());
        route = add(new CheckBox(this), R.string.automation_route);
        place = add(new EditText(this), 0);
        place.setSingleLine();
        place.setHint(R.string.automation_hint);
        place.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        place.setImeOptions(android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        review = button(R.string.routine_review, v -> preview());
        review.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xff006751));
        review.setTextColor(0xffffffff);
        status = add(new TextView(this), 0);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        button(R.string.routine_save, v -> save());
        button(R.string.automation_reset, v -> new AlertDialog.Builder(this)
                .setMessage(R.string.automation_confirm_reset).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, i) -> {
                    if (!WakeService.canHearCommand(this)) return;
                    var reset = prefs.edit().remove("plan" + selected);
                    if (selected == pinned()) reset.remove(PINNED);
                    reset.apply();
                    load(selected, null);
                }).show());
        button(R.string.routine_close, v -> finish());
        for (CheckBox box : new CheckBox[]{battery, volume, light, route}) {
            box.setFilterTouchesWhenObscured(true);
            box.setOnClickListener(v -> {
                if (box == route && !route.isChecked()) place.setText("");
                refresh();
            });
        }
        int preset = state == null ? getIntent().getIntExtra("preset", -1) : state.getInt("preset");
        boolean requested = preset == AutomationPlan.FAVORITE;
        if (requested || preset < 0) preset = pinned();
        load(preset < 0 || preset >= templates.length ? AutomationPlan.CUSTOM : preset,
                state == null ? null : state.getString("draft"));
        if (requested && preset < 0) status.setText(R.string.favorite_missing);
    }

    private int pinned() { return AutomationPlan.favorite(prefs.getAll().get(PINNED)); }

    private void chooseFavorite() {
        if (prompt != null || !WakeService.canHearCommand(this)) return;
        int index = selected;
        if (index == pinned()) {
            prefs.edit().remove(PINNED).apply();
            refresh();
            status.setText(R.string.favorite_removed);
            return;
        }
        AutomationPlan selectedPlan = plan();
        if (selectedPlan.empty()) { status.setText(R.string.routine_empty); return; }
        // Store a bounded template ID and typed settings only. Do not retain destination or text.
        long deadline = SystemClock.elapsedRealtime() + 45_000;
        prompt = new AlertDialog.Builder(this).setTitle(templates[index])
                .setMessage(R.string.favorite_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.routine_save, (d, i) -> {
                    if (prompt != d || SystemClock.elapsedRealtime() >= deadline || selected != index || !plan().equals(selectedPlan)
                            || !WakeService.canHearCommand(this)) return;
                    prefs.edit().putString("plan" + index, selectedPlan.encode()).putInt(PINNED, index).apply();
                    refresh();
                    status.setText(getString(R.string.favorite_saved, templates[index]));
                }).create();
        prompt.setOnDismissListener(d -> {
            if (prompt == d) prompt = null;
            review.removeCallbacks(expire);
        });
        prompt.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prompt.show();
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        review.postDelayed(expire, 45_000);
    }

    private AutomationPlan plan() {
        return new AutomationPlan(battery.isChecked(), volume.isChecked() ? level.getProgress() : -1,
                light.isChecked() ? brightness.getProgress() : -1, transport, route.isChecked());
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("preset", selected);
        state.putString("draft", plan().encode());
        super.onSaveInstanceState(state);
    }

    private void save() {
        if (!WakeService.canHearCommand(this)) { status.setText(R.string.wake_unlock); return; }
        if (plan().empty()) { status.setText(R.string.routine_empty); return; }
        prefs.edit().putString("plan" + selected, plan().encode()).apply();
        status.setText(R.string.routine_saved);
    }

    private void load(int index, String draft) {
        selected = index;
        Object raw = draft != null ? draft : prefs.getAll().get("plan" + index);
        AutomationPlan p = AutomationPlan.restore(index, raw instanceof String text ? text : null);
        template.setText(getString(R.string.automation_template, templates[index]));
        battery.setChecked(p.battery());
        volume.setChecked(p.volume() >= 0);
        level.setProgress(p.volume() < 0 ? 30 : p.volume());
        light.setChecked(p.brightness() >= 0);
        brightness.setProgress(p.brightness() < 0 ? 50 : p.brightness());
        transport = p.media();
        route.setChecked(p.directions());
        place.setText("");
        refresh();
    }

    private void refresh() {
        volume.setText(getString(R.string.routine_media, level.getProgress()));
        light.setText(getString(R.string.automation_light, brightness.getProgress()));
        level.setVisibility(volume.isChecked() ? View.VISIBLE : View.GONE);
        brightness.setVisibility(light.isChecked() ? View.VISIBLE : View.GONE);
        media.setText(getString(R.string.automation_player, operations[transport]));
        place.setVisibility(route.isChecked() ? View.VISIBLE : View.GONE);
        boolean starred = pinned() == selected;
        favorite.setText(starred ? R.string.favorite_unpin : R.string.favorite_pin);
        favorite.setEnabled(starred || !plan().empty());
        review.setEnabled(!plan().empty());
        status.setText(plan().empty() ? R.string.routine_empty : R.string.automation_help);
    }

    private record Step(String label, AutomationActions.Prepared prepared) {}

    private String label(AutomationActions.Prepared step) {
        return switch (step.input().kind()) {
            case BATTERY -> battery.getText().toString();
            case VOLUME_SET -> volume.getText().toString();
            case BRIGHTNESS_SET -> light.getText().toString();
            case DIRECTIONS -> getString(R.string.automation_direction, step.input().destination());
            case PLAY, PAUSE, NEXT, PREVIOUS -> step.player() == null ? operations[transport]
                    : getString(R.string.automation_review_player, operations[transport], step.player().getPackageName());
            default -> throw new IllegalArgumentException();
        };
    }

    private void report(List<Step> steps, AutomationRun.Report result) {
        if (!WakeService.canHearCommand(this)) {
            status.setText(R.string.wake_unlock);
            return;
        }
        if (result.preflight()) {
            status.setText(getString(R.string.sequence_unavailable_step, result.failure() + 1,
                    steps.get(result.failure()).label(), result.messages().get(0)));
            return;
        }
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < result.messages().size(); i++) {
            text.append(i + 1).append(". ").append(steps.get(i).label()).append("\n");
            String message = result.messages().get(i);
            text.append(i == result.failure() ? getString(R.string.sequence_failed_step, i + 1,
                    steps.size(), message) : message).append("\n\n");
        }
        status.setText(text.toString().trim());
    }

    private void preview() {
        if (prompt != null || !WakeService.canHearCommand(this)) return;
        AutomationPlan p = plan();
        String target = place.getText().toString().trim();
        if (p.empty()) { status.setText(R.string.routine_empty); return; }
        if (p.directions() && !MapRequest.safe(target)) {
            place.setError(getString(R.string.automation_invalid_place));
            place.requestFocus();
            return;
        }
        List<Step> steps = new ArrayList<>();
        for (var input : p.steps(target)) {
            var prepared = AutomationActions.prepare(this, input);
            if (prepared.problem() != 0) {
                status.setText(getString(R.string.sequence_unavailable_step, steps.size() + 1,
                        label(prepared), getString(prepared.problem())));
                return;
            }
            steps.add(new Step(label(prepared), prepared));
        }
        StringBuilder message = new StringBuilder();
        int number = 0;
        for (var step : steps) message.append(++number).append(". ").append(step.label()).append("\n");
        message.append('\n').append(getString(R.string.automation_check_first));
        long deadline = SystemClock.elapsedRealtime() + 45000;
        prompt = new AlertDialog.Builder(this).setTitle(templates[selected]).setMessage(message)
                .setNegativeButton(android.R.string.cancel, (d, i) -> status.setText(R.string.command_cancelled))
                .setPositiveButton(R.string.routine_apply, (d, i) -> {
                    if (prompt != d || !plan().equals(p) || !target.equals(place.getText().toString().trim())) {
                        status.setText(R.string.routine_expired);
                        return;
                    }
                    prompt = null;
                    // Recheck the entire plan before the first write, then recheck each target at dispatch.
                    var result = AutomationRun.apply(steps, step -> {
                        if (SystemClock.elapsedRealtime() >= deadline) return getString(R.string.routine_expired);
                        var current = AutomationActions.prepare(this, step.prepared().input());
                        int problem = current.changed(step.prepared());
                        return problem == 0 ? null : getString(problem);
                    }, step -> SystemClock.elapsedRealtime() >= deadline
                            ? DeviceCommands.Result.failed(this, R.string.routine_expired)
                            : AutomationActions.execute(this, step.prepared()));
                    report(steps, result);
                }).create();
        prompt.setOnDismissListener(d -> {
            if (prompt == d) prompt = null;
            review.removeCallbacks(expire);
        });
        prompt.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prompt.show();
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        review.postDelayed(expire, 45000);
    }

    @Override protected void onPause() {
        if (prompt != null) { prompt.dismiss(); prompt = null; }
        super.onPause();
    }
}

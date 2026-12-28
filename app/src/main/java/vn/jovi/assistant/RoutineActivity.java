package vn.jovi.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.SeekBar;
import android.widget.TextView;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class RoutineActivity extends Activity {
    private SharedPreferences saved;
    private CheckBox volume, alarm;
    private SeekBar level;
    private Button time, review, forget;
    private TextView status;
    private int minutes;
    private AlertDialog prompt;
    private final Runnable expire = () -> {
        if (prompt != null) {
            prompt.dismiss();
            status.setText(R.string.routine_expired);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!PolicyConsent.accepted(this)) { finish(); return; }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xfff4f8f6));
        setContentView(R.layout.routine);
        findViewById(R.id.routine_page).setOnApplyWindowInsetsListener((v, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                var bars = insets.getInsets(android.view.WindowInsets.Type.systemBars()
                        | android.view.WindowInsets.Type.displayCutout());
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return insets;
        });
        saved = getSharedPreferences("bedtime", MODE_PRIVATE);
        volume = findViewById(R.id.routine_volume);
        alarm = findViewById(R.id.routine_alarm);
        level = findViewById(R.id.routine_level);
        time = findViewById(R.id.routine_time);
        status = findViewById(R.id.routine_status);
        forget = findViewById(R.id.routine_forget);
        review = findViewById(R.id.routine_review);
        BedtimePlan defaults = BedtimePlan.restore(saved.getAll());
        volume.setChecked(defaults.setVolume());
        alarm.setChecked(defaults.setAlarm());
        level.setProgress(defaults.percent());
        minutes = state != null ? state.getInt("minutes", defaults.minutes()) : defaults.minutes();
        if (minutes < 0 || minutes >= 1440) minutes = defaults.minutes();
        for (View control : new View[]{volume, alarm, level, time, review, forget, findViewById(R.id.routine_save)})
            control.setFilterTouchesWhenObscured(true);
        volume.setOnCheckedChangeListener((b, value) -> update());
        alarm.setOnCheckedChangeListener((b, value) -> update());
        level.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int progress, boolean user) { update(); }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        time.setOnClickListener(v -> new TimePickerDialog(this, (picker, h, m) -> {
            minutes = h * 60 + m;
            update();
        }, minutes / 60, minutes % 60, true).show());
        review.setOnClickListener(v -> reviewPlan());
        findViewById(R.id.routine_save).setOnClickListener(v -> {
            if (!WakeService.canHearCommand(this)) { status.setText(R.string.wake_unlock); return; }
            BedtimePlan p = plan();
            saved.edit().putBoolean("volume", p.setVolume()).putInt("percent", p.percent())
                    .putBoolean("alarm", p.setAlarm()).putInt("minutes", p.minutes()).apply();
            update();
            status.setText(R.string.routine_saved);
        });
        forget.setOnClickListener(v -> {
            if (!WakeService.canHearCommand(this)) { status.setText(R.string.wake_unlock); return; }
            saved.edit().clear().apply();
            update();
            status.setText(R.string.routine_forgotten);
        });
        findViewById(R.id.routine_close).setOnClickListener(v -> finish());
        update();
    }

    private BedtimePlan plan() {
        return new BedtimePlan(volume.isChecked(), level.getProgress(), alarm.isChecked(), minutes);
    }

    private void update() {
        BedtimePlan p = plan();
        level.setEnabled(p.setVolume());
        time.setEnabled(p.setAlarm());
        volume.setText(getString(R.string.routine_media, p.percent()));
        time.setText(getString(R.string.routine_pick, p.time().toString()));
        review.setEnabled(!p.empty());
        findViewById(R.id.routine_save).setEnabled(!p.empty());
        forget.setVisibility(saved.contains("volume") ? View.VISIBLE : View.GONE);
        status.setText(p.empty() ? R.string.routine_empty : R.string.routine_note);
    }

    private void reviewPlan() {
        if (prompt != null || !WakeService.canHearCommand(this)) return;
        BedtimePlan p = plan();
        ZonedDateTime now = ZonedDateTime.now();
        long start = SystemClock.elapsedRealtime();
        if (!p.stillValid(now, now, 0)) {
            status.setText(R.string.routine_bad_time);
            return;
        }
        StringBuilder summary = new StringBuilder();
        if (p.setVolume()) summary.append(getString(R.string.routine_media, p.percent())).append('\n');
        if (p.setAlarm()) summary.append(getString(R.string.routine_when, p.time().toString(),
                p.alarm(now).date(now).format(DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.ROOT)))).append('\n');
        summary.append('\n').append(getString(R.string.routine_partial));
        prompt = new AlertDialog.Builder(this).setTitle(R.string.routine_title)
                .setMessage(summary.toString()).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.routine_apply, (dialog, which) -> {
                    if (prompt != dialog || !p.equals(plan()) || !WakeService.canHearCommand(this)
                            || !p.stillValid(now, ZonedDateTime.now(), SystemClock.elapsedRealtime() - start)) {
                        status.setText(R.string.routine_expired);
                        return;
                    }
                    prompt = null;
                    StringBuilder report = new StringBuilder();
                    if (p.setVolume()) DeviceCommands.run(this, p.volumeCommand(),
                            result -> report.append(result).append('\n'));
                    if (p.setAlarm()) {
                        if (p.stillValid(now, ZonedDateTime.now(), SystemClock.elapsedRealtime() - start)
                                && WakeService.canHearCommand(this)) {
                            ClockCommands.run(this, p.alarmCommand(now), result -> report.append(result));
                        } else report.append(getString(R.string.routine_expired));
                    }
                    status.setText(report.toString().trim());
                }).create();
        prompt.setOnDismissListener(dialog -> {
            if (dialog == prompt) prompt = null;
            review.removeCallbacks(expire);
        });
        prompt.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        prompt.show();
        prompt.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        review.postDelayed(expire, 45_000);
    }

    @Override protected void onPause() {
        if (prompt != null) {
            prompt.dismiss();
            prompt = null;
        }
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("minutes", minutes);
        super.onSaveInstanceState(state);
    }

    @Override protected void onRestoreInstanceState(Bundle state) {
        super.onRestoreInstanceState(state);
        update();
    }
}


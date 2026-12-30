package vn.jovi.assistant;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.NotificationManager;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.InputFilter;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import vn.jovi.assistant.PlannerStore.Item;

public final class PlannerActivity extends Activity {
    private static final int MIC = 81, NOTIFY = 82;
    private static final int GREEN = 0xff17604e, PALE = 0xffe0f0e8, INK = 0xff172d29;
    private static final String DRAFT = "planner_draft";
    private static final String REMINDER = "planner_reminder";
    private PlannerReminder reminder;
    private final List<Item> items = new ArrayList<>();
    private LocalDate day = LocalDate.now();
    private boolean all, saving, asked, notificationPrompt;
    private int generation;
    private LinearLayout page;
    private ScrollView scroll;
    private DateTimeFormatter date, time;
    private AlertDialog editor;
    private VoiceInput voice;
    private Runnable resumeMic;
    private Button mic;
    private Runnable restore;
    // Search terms and note drafts stay in process memory, never in saved state.
    private record Editing(Item original, String id, String body, LocalDateTime start,
                           PlannerSchedule.Repeat repeat, boolean done, boolean remind) {}
    private record Retained(Editing editing, String search, boolean unfinished, PlannerReminder reminder) {}
    private Editing pending;
    private String search = "";
    private boolean unfinished;
    private AlertDialog searchDialog, deleteDialog;

    public static void open(Context context, String draft) {
        Intent intent = new Intent(context, PlannerActivity.class);
        if (draft != null && !draft.trim().isEmpty()) intent.putExtra(DRAFT, draft);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    static void openReminder(Context context, ReminderCommands.Draft draft, PlannerReminder.Recent previous) {
        String token = PlannerReminder.offer(draft, previous, SystemClock.elapsedRealtime());
        // The delayed task holds only an opaque token, never the draft, Context or activity.
        new Handler(Looper.getMainLooper()).postDelayed(
                () -> PlannerReminder.take(token, SystemClock.elapsedRealtime()), 45_000L);
        Intent intent = new Intent(context, PlannerActivity.class).putExtra(REMINDER, token);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        // A notification issued by a previous version may still open this activity.
        if (!PolicyConsent.accepted(this)) {
            startActivity(new Intent(this, MainActivity.class));
            finish();
            return;
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        var locale = getResources().getConfiguration().getLocales().get(0);
        date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale);
        time = DateTimeFormatter.ofPattern("HH:mm", locale);
        scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xfff4f8f6);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                var bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return insets;
        });
        page = column(18);
        scroll.addView(page);
        setContentView(scroll);
        label(page, getString(R.string.planner_loading), 17);
        asked = getSharedPreferences("planner_permissions", MODE_PRIVATE).getBoolean("asked", false);
        if (saved != null) {
            day = LocalDate.ofEpochDay(saved.getLong("day", day.toEpochDay()));
            all = saved.getBoolean("all");
        }
        if (getLastNonConfigurationInstance() instanceof Retained last) {
            pending = last.editing();
            search = last.search();
            unfinished = last.unfinished();
            reminder = last.reminder();
        } else if (getIntent().hasExtra(REMINDER)) {
            reminder = PlannerReminder.take(getIntent().getStringExtra(REMINDER), SystemClock.elapsedRealtime());
            getIntent().removeExtra(REMINDER);
            if (reminder == null) toast(R.string.command_cancelled);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putLong("day", day.toEpochDay());
        state.putBoolean("all", all);
        super.onSaveInstanceState(state);
    }

    @Override public Object onRetainNonConfigurationInstance() {
        if (!saving && restore != null) restore.run();
        return new Retained(pending, search, unfinished, reminder);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!PolicyConsent.accepted(this)) { finish(); return; }
        if (!isFinishing() && !saving) update(null, null);
    }

    @Override protected void onPause() {
        stopVoice();
        if (deleteDialog != null) deleteDialog.dismiss();
        super.onPause();
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) promptIfNeeded();
    }

    private void promptIfNeeded() {
        if (notificationPrompt && hasWindowFocus() && !isFinishing() && !isDestroyed()) {
            notificationPrompt = false;
            if (!PlannerReceiver.allowed(this)) enableNotifications();
        }
    }

    @Override protected void onDestroy() {
        generation++;
        if (editor != null) editor.dismiss();
        if (searchDialog != null) searchDialog.dismiss();
        if (deleteDialog != null) deleteDialog.dismiss();
        super.onDestroy();
    }

    private void update(Item old, Item replacement) {
        boolean mutation = old != null || replacement != null;
        if (saving) return;
        if (mutation && !WakeService.canHearCommand(this)) {
            if (editor != null) editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
            toast(R.string.wake_unlock);
            return;
        }
        saving = mutation;
        int token = ++generation;
        Context app = getApplicationContext();
        PlannerStore.IO.execute(() -> {
            try {
                PlannerStore store = new PlannerStore(app);
                List<Item> rows = store.read();
                if (!PlannerStore.replace(rows, old, replacement)) {
                    failure(token, R.string.planner_changed);
                    return;
                }
                if (mutation) {
                    store.write(rows);
                    PlannerReminder.saved(replacement, ZonedDateTime.now(), SystemClock.elapsedRealtime());
                }
                int warning = 0;
                try {
                    if (old != null) app.getSystemService(NotificationManager.class)
                            .cancel(old.id, PlannerReceiver.ALERT);
                    PlannerReceiver.sync(app, store, rows);
                } catch (Exception unavailable) {
                    warning = R.string.planner_alarm_error;
                }
                int alert = warning;
                runOnUiThread(() -> {
                    if (token != generation || isFinishing()) return;
                    saving = false;
                    if (mutation && editor != null) {
                        editor.dismiss();
                        search = "";
                        unfinished = false;
                    }
                    items.clear();
                    items.addAll(rows);
                    if (replacement != null && !replacement.schedule.occursOn(day))
                        day = replacement.schedule.start.toLocalDate();
                    String target = getIntent().getStringExtra(PlannerReceiver.TARGET);
                    Item focus = find(rows, target);
                    getIntent().removeExtra(PlannerReceiver.TARGET);
                    if (focus != null) {
                        long occurrence = Math.max(0, focus.delivered);
                        day = focus.schedule.at(occurrence).toLocalDate();
                        all = false;
                    }
                    render();
                    if (alert != 0) toast(alert);
                    if (editor == null && !mutation) {
                        String draft = getIntent().getStringExtra(DRAFT);
                        getIntent().removeExtra(DRAFT);
                        if (pending != null) {
                            Editing cached = pending;
                            pending = null;
                            // Preserve the original snapshot, so rotation cannot bypass the conflict check.
                            edit(cached);
                        } else if (reminder != null) {
                            var request = reminder;
                            reminder = null;
                            Item proposed = request.proposed(rows, ZonedDateTime.now(), SystemClock.elapsedRealtime());
                            if (proposed == null) toast(R.string.planner_changed);
                            else edit(request.original(rows), proposed);
                        } else if (focus != null) edit(focus, focus);
                        else if (draft != null) edit(null, fresh(draft));
                    }
                    if (Build.VERSION.SDK_INT >= 33 && replacement != null && replacement.remind
                            && !replacement.done && !asked && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                            != PackageManager.PERMISSION_GRANTED) {
                        notificationPrompt = true;
                        promptIfNeeded();
                    }
                });
            } catch (Exception unavailable) {
                failure(token, R.string.planner_error);
            }
        });
    }

    private static Item find(List<Item> rows, String id) {
        for (Item row : rows) if (row.id.equals(id)) return row;
        return null;
    }

    private void failure(int token, int message) {
        runOnUiThread(() -> {
            if (token != generation || isFinishing()) return;
            saving = false;
            if (editor != null) {
                editor.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
                toast(message);
            } else {
                page.removeAllViews();
                label(page, getString(message), 18);
                button(page, R.string.planner_retry, true, () -> update(null, null));
            }
        });
    }

    private Item fresh(String body) {
        LocalDateTime start = LocalDateTime.now().plusMinutes(30).withSecond(0).withNano(0);
        if (!day.equals(LocalDate.now())) start = day.atTime(9, 0);
        return new Item(UUID.randomUUID().toString(), body,
                new PlannerSchedule(start, PlannerSchedule.Repeat.ONCE), false, false, -1);
    }

    private void render() {
        page.removeAllViews();
        label(page, getString(R.string.planner_title), 28);
        label(page, getString(R.string.planner_local), 14);
        button(page, R.string.planner_add, true, () -> edit(null, fresh("")));
        LinearLayout tabs = row(page);
        button(tabs, R.string.planner_day, !all, () -> { all = false; render(); });
        button(tabs, R.string.planner_all, all, () -> { all = true; render(); });
        if (!all) {
            button(page, R.string.planner_today, false, () -> pick(day, d -> { day = d; render(); }))
                    .setText(date.format(day));
            LinearLayout nav = row(page);
            button(nav, R.string.planner_previous, false, () -> { day = day.minusDays(1); render(); });
            button(nav, R.string.planner_today, false, () -> { day = LocalDate.now(); render(); });
            button(nav, R.string.planner_next, false, () -> { day = day.plusDays(1); render(); });
        }
        if (!items.isEmpty() || !search.isEmpty() || unfinished) {
            LinearLayout filters = row(page);
            button(filters, R.string.planner_search, !search.isEmpty(), this::showSearch);
            button(filters, R.string.planner_unfinished, unfinished, () -> {
                unfinished = !unfinished;
                render();
            }).setSelected(unfinished);
            if (!search.isEmpty()) {
                button(page, R.string.planner_clear_search, false, () -> { search = ""; render(); })
                        .setText(getString(R.string.planner_clear_search, search));
            }
        }
        boolean off = !PlannerReceiver.allowed(this);
        if (off && items.stream().anyMatch(it -> it.remind && !it.done)) {
            label(page, getString(R.string.planner_denied), 15);
            button(page, R.string.planner_enable, false, this::enableNotifications);
        }
        List<Item> visible = new ArrayList<>();
        PlannerFilter filter = new PlannerFilter(search, unfinished);
        for (Item item : items) {
            if ((all || item.schedule.occursOn(day)) && filter.matches(item.body, item.done)) visible.add(item);
        }
        visible.sort(Comparator.comparing((Item it) -> it.done).thenComparing(it ->
                all ? it.schedule.start : day.atTime(it.schedule.start.toLocalTime())));
        if (visible.isEmpty()) label(page, getString(search.isEmpty() && !unfinished
                ? R.string.planner_empty : R.string.planner_no_matches), 16);
        else {
            int remaining = 0;
            for (Item item : visible) if (!item.done) remaining++;
            label(page, getString(R.string.planner_summary, visible.size(), remaining, visible.size() - remaining), 16);
        }
        for (Item item : visible) {
            LinearLayout card = column(13);
            card.setBackground(shape(0xffffffff));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(12);
            page.addView(card, lp);
            String details = (all ? date.format(item.schedule.start) + "  " : "")
                    + time.format(item.schedule.start) + " · " + repeats()[item.schedule.repeat.ordinal()];
            if (item.remind && !item.done) details += " · " + getString(R.string.planner_alert);
            label(card, details, 14);
            TextView text = label(card, item.body, 18);
            text.setMaxLines(5);
            text.setEllipsize(android.text.TextUtils.TruncateAt.END);
            CheckBox done = new CheckBox(this);
            done.setText(item.schedule.repeat == PlannerSchedule.Repeat.ONCE
                    ? R.string.planner_done : R.string.planner_series);
            done.setChecked(item.done);
            done.setFilterTouchesWhenObscured(true);
            done.setOnClickListener(v -> {
                done.setChecked(item.done);
                if (!saving) update(item, new Item(item.id, item.body, item.schedule,
                        !item.done, item.remind, item.delivered));
            });
            card.addView(done);
            LinearLayout actions = row(card);
            button(actions, R.string.planner_edit, false, () -> edit(item, item));
            button(actions, R.string.planner_delete, false, () -> confirmDeletion(item));
        }
    }

    private void confirmDeletion(Item item) {
        if (saving || deleteDialog != null || !WakeService.canHearCommand(this)) return;
        deleteDialog = new AlertDialog.Builder(this).setMessage(R.string.planner_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.planner_delete, (d, w) -> update(item, null)).create();
        deleteDialog.setOnDismissListener(d -> deleteDialog = null);
        deleteDialog.show();
        deleteDialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }

    private void showSearch() {
        if (saving || searchDialog != null || !WakeService.canHearCommand(this)) return;
        EditText query = new EditText(this);
        query.setSingleLine();
        query.setHint(R.string.planner_search_hint);
        query.setFilters(new InputFilter[]{new InputFilter.LengthFilter(120)});
        query.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        query.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING | EditorInfo.IME_ACTION_SEARCH);
        query.setSaveEnabled(false);
        query.setText(search);
        query.setSelection(query.length());
        LinearLayout content = column(16);
        content.addView(query);
        PromptSubmission submission = new PromptSubmission();
        searchDialog = new AlertDialog.Builder(this).setTitle(R.string.planner_search)
                .setView(content).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.planner_search, (d, w) -> {
                    // An empty query intentionally clears the active filter.
                    if (!submission.claim(d == searchDialog)) return;
                    search = query.getText().toString().trim();
                    if (!search.isEmpty()) all = true;
                    render();
                    scroll.scrollTo(0, 0);
                }).create();
        searchDialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        searchDialog.setOnDismissListener(d -> searchDialog = null);
        searchDialog.show();
        submission.bind(query, searchDialog.getButton(AlertDialog.BUTTON_POSITIVE), EditorInfo.IME_ACTION_SEARCH);
        query.requestFocus();
    }

    private String[] repeats() {
        return new String[]{getString(R.string.planner_once), getString(R.string.planner_daily),
                getString(R.string.planner_weekly), getString(R.string.planner_monthly),
                getString(R.string.planner_weekdays)};
    }

    private void edit(Item old, Item initial) {
        edit(new Editing(old, initial.id, initial.body, initial.schedule.start, initial.schedule.repeat,
                initial.done, initial.remind));
    }

    private void edit(Editing initial) {
        if (saving || editor != null || !WakeService.canHearCommand(this)) return;
        Item old = initial.original();
        ScrollView content = new ScrollView(this);
        LinearLayout box = column(16);
        content.addView(box);
        EditText body = new EditText(this);
        body.setHint(R.string.planner_hint);
        body.setMinLines(2);
        body.setMaxLines(5);
        body.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4000)});
        body.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        body.setImeOptions(EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        body.setSaveEnabled(false);
        body.setText(initial.body);
        box.addView(body);
        mic = button(box, R.string.planner_speak, false, () -> dictate(body));
        label(box, getString(R.string.planner_start), 14);
        LocalDateTime[] start = {initial.start()};
        Button dateButton = button(box, R.string.planner_today, false, () -> {});
        dateButton.setText(date.format(start[0]));
        dateButton.setOnClickListener(v -> pick(start[0].toLocalDate(), picked -> {
            start[0] = picked.atTime(start[0].toLocalTime());
            dateButton.setText(date.format(start[0]));
        }));
        Button timeButton = button(box, R.string.planner_today, false, () -> {});
        timeButton.setText(time.format(start[0]));
        timeButton.setOnClickListener(v -> new TimePickerDialog(this, (picker, h, m) -> {
            start[0] = start[0].toLocalDate().atTime(LocalTime.of(h, m));
            timeButton.setText(time.format(start[0]));
        }, start[0].getHour(), start[0].getMinute(), true).show());
        label(box, getString(R.string.planner_repeat), 14);
        Spinner repeat = new Spinner(this);
        repeat.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, repeats()));
        repeat.setSelection(initial.repeat().ordinal());
        box.addView(repeat, -1, dp(48));
        if (old != null && old.schedule.repeat != PlannerSchedule.Repeat.ONCE)
            label(box, getString(R.string.planner_series_edit), 14);
        CheckBox notify = new CheckBox(this);
        notify.setText(R.string.planner_alert);
        notify.setChecked(initial.remind);
        box.addView(notify);
        label(box, getString(R.string.planner_timing), 14);
        editor = new AlertDialog.Builder(this)
                .setTitle(old == null ? R.string.planner_add : R.string.planner_edit)
                .setView(content).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.planner_save, null).create();
        editor.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        editor.setOnDismissListener(dialog -> {
            stopVoice();
            resumeMic = null;
            restore = null;
            editor = null;
        });
        editor.show();
        restore = () -> pending = new Editing(old, initial.id, body.getText().toString(), start[0],
                PlannerSchedule.Repeat.values()[repeat.getSelectedItemPosition()], initial.done, notify.isChecked());
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (saving || editor == null || !editor.isShowing()) return;
            String value = body.getText().toString().trim();
            if (value.isEmpty()) {
                body.setError(getString(R.string.planner_hint));
                return;
            }
            PlannerSchedule.Repeat cycle = PlannerSchedule.Repeat.values()[repeat.getSelectedItemPosition()];
            if (cycle == PlannerSchedule.Repeat.WEEKDAYS && start[0].getDayOfWeek().getValue() > 5) {
                toast(R.string.planner_weekend_start);
                return;
            }
            boolean unchanged = old != null && old.remind && old.schedule.start.equals(start[0])
                    && old.schedule.repeat == cycle;
            if (notify.isChecked() && !unchanged && !initial.done && !start[0].isAfter(LocalDateTime.now())) {
                toast(R.string.planner_past);
                return;
            }
            stopVoice();
            v.setEnabled(false);
            update(old, new Item(initial.id, value, new PlannerSchedule(start[0], cycle), initial.done,
                    notify.isChecked(), -1));
        });
    }

    private void dictate(EditText body) {
        if (voice != null) {
            stopVoice();
            return;
        }
        if (!VoicePack.selected(this).available(this)) {
            toast(R.string.mini_pack_required);
            return;
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            resumeMic = () -> dictate(body);
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, MIC);
            return;
        }
        mic.setText(R.string.planner_stop);
        voice = new VoiceInput(this, false);
        voice.listen(() -> toast(R.string.planner_listening), phrase -> {
            stopVoice();
            if (editor == null || !editor.isShowing()) return;
            if (body.length() > 0) body.append(" ");
            body.append(phrase);
        }, error -> {
            stopVoice();
            Toast.makeText(this, error, Toast.LENGTH_LONG).show();
        });
    }

    private void stopVoice() {
        if (voice != null) {
            voice.close();
            voice = null;
            mic.setText(R.string.planner_speak);
        }
    }

    private void enableNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED && (!asked ||
                shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
            asked = true;
            getSharedPreferences("planner_permissions", MODE_PRIVATE).edit().putBoolean("asked", true).apply();
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, NOTIFY);
            return;
        }
        try {
            Intent intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
            if (getSystemService(NotificationManager.class).areNotificationsEnabled())
                intent.setAction(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, PlannerReceiver.CHANNEL);
            startActivity(intent);
        } catch (RuntimeException unavailable) {
            toast(R.string.planner_denied);
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(request, permissions, grants);
        if (request == MIC && resumeMic != null) {
            Runnable again = resumeMic;
            resumeMic = null;
            if (grants.length > 0 && grants[0] == PackageManager.PERMISSION_GRANTED) {
                if (editor != null && editor.isShowing() && !isFinishing() && !isDestroyed()
                        && WakeService.canHearCommand(this)) again.run();
            }
            else toast(R.string.planner_mic);
        } else if (request == NOTIFY) update(null, null);
    }

    private void pick(LocalDate current, Consumer<LocalDate> action) {
        new DatePickerDialog(this, (view, y, m, d) -> action.accept(LocalDate.of(y, m + 1, d)),
                current.getYear(), current.getMonthValue() - 1, current.getDayOfMonth()).show();
    }

    private LinearLayout column(int padding) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int p = dp(padding);
        box.setPadding(p, p, p, p);
        return box;
    }

    private LinearLayout row(LinearLayout parent) {
        LinearLayout box = new LinearLayout(this);
        parent.addView(box, -1, -2);
        return box;
    }

    private GradientDrawable shape(int color) {
        GradientDrawable shape = new GradientDrawable();
        shape.setCornerRadius(dp(15));
        shape.setColor(color);
        return shape;
    }

    private TextView label(LinearLayout parent, String value, int size) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(INK);
        if (size >= 18) text.setTypeface(Typeface.DEFAULT_BOLD);
        text.setPadding(0, dp(5), 0, dp(5));
        parent.addView(text);
        return text;
    }

    private Button button(LinearLayout parent, int title, boolean primary, Runnable task) {
        Button b = new Button(this);
        b.setText(title);
        b.setTextSize(15);
        b.setAllCaps(false);
        b.setMinHeight(dp(48));
        b.setPadding(dp(6), dp(4), dp(6), dp(4));
        b.setTextColor(primary ? 0xffffffff : GREEN);
        b.setBackground(shape(primary ? GREEN : PALE));
        b.setFilterTouchesWhenObscured(true);
        b.setOnClickListener(v -> task.run());
        LinearLayout.LayoutParams lp = parent.getOrientation() == LinearLayout.HORIZONTAL
                ? new LinearLayout.LayoutParams(0, -2, 1) : new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(2), dp(5), dp(2), dp(3));
        parent.addView(b, lp);
        return b;
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private void toast(int id) { Toast.makeText(this, id, Toast.LENGTH_LONG).show(); }
}

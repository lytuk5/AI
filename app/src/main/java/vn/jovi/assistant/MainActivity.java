package vn.jovi.assistant;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.net.Uri;
import android.provider.Settings;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.Button;
import android.widget.ScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends Activity {
    private static final int INK = 0xff172d29;
    private static final int MUTED = 0xff405953;
    private static final int ACCENT = 0xff17604e;
    private static final int PAGE = 0xfff4f8f6;
    private static final int SURFACE = 0xffffffff;
    private static final int MINT = 0xffe0f0e8;

    private LinearLayout settings;

    private TextView status;
    private android.widget.CheckBox screenOff;
    private boolean enableScreenOffPending;
    private VoiceInput voice;
    private boolean systemVoicePending;
    private boolean systemVoiceLaunched;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (getSharedPreferences("jovi_gemini", MODE_PRIVATE).contains("key")) {
            deleteSharedPreferences("jovi_gemini");
        }
        enableScreenOffPending = state != null && state.getBoolean("enable_screen_off_pending");
        Boolean retainedVoice = (Boolean) getLastNonConfigurationInstance();
        systemVoiceLaunched = retainedVoice != null ? retainedVoice
                : state != null && state.getBoolean("system_voice_launched");
        systemVoicePending = systemVoiceLaunched;
        if (systemVoiceLaunched && retainedVoice == null) WakeService.pauseForCommand();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(PAGE);
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(24), dp(20), dp(28));
        scroll.addView(layout);
        scroll.setOnApplyWindowInsetsListener((view, insets) -> {
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            }
            return insets;
        });

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView avatar = new ImageView(this);
        avatar.setImageResource(R.drawable.jovi_avatar);
        avatar.setScaleType(ImageView.ScaleType.CENTER_CROP);
        avatar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        avatar.setBackground(rounded(MINT));
        avatar.setClipToOutline(true);
        header.addView(avatar, new LinearLayout.LayoutParams(dp(64), dp(64)));
        LinearLayout identity = new LinearLayout(this);
        identity.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams identitySize = new LinearLayout.LayoutParams(0, -2, 1);
        identitySize.setMarginStart(dp(14));
        header.addView(identity, identitySize);
        identity.addView(heading(R.string.app_name, 32));
        identity.addView(label(getString(R.string.subtitle), 15, MUTED, false));
        layout.addView(header);

        LinearLayout voiceCard = card(layout, 24, MINT);
        status = label(getString(R.string.ready), 17, INK, true);
        status.setGravity(Gravity.CENTER);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        voiceCard.addView(status, new LinearLayout.LayoutParams(-1, -2));

        Button listen = action(getString(R.string.listen), ACCENT, SURFACE);
        var microphone = getDrawable(android.R.drawable.ic_btn_speak_now).mutate();
        microphone.setTint(SURFACE);
        microphone.setBounds(0, 0, dp(24), dp(24));
        listen.setCompoundDrawablesRelative(microphone, null, null, null);
        listen.setCompoundDrawablePadding(dp(8));
        listen.setTextSize(18);
        listen.setMinHeight(dp(60));
        LinearLayout.LayoutParams listenSize = new LinearLayout.LayoutParams(-1, -2);
        listenSize.topMargin = dp(14);
        voiceCard.addView(listen, listenSize);
        boolean vietnamese = usesVietnamese();
        Button alternateVoice = action(getString(vietnamese ? R.string.offline_voice : R.string.system_voice),
                MINT, ACCENT);
        voiceCard.addView(alternateVoice, new LinearLayout.LayoutParams(-1, -2));
        listen.setOnClickListener(view -> {
            if (vietnamese) startSystemVoice();
            else startListeningWithPermission();
        });
        alternateVoice.setOnClickListener(view -> {
            if (vietnamese) startListeningWithPermission();
            else startSystemVoice();
        });

        LinearLayout examples = card(layout, 16, SURFACE);
        examples.addView(heading(R.string.examples, 19));
        addExample(examples, R.string.example_tiktok);
        addExample(examples, R.string.example_youtube);

        LinearLayout settingsCard = card(layout, 16, SURFACE);
        Button settingsToggle = action(getString(R.string.home_settings_show), SURFACE, INK);
        settingsCard.addView(settingsToggle, new LinearLayout.LayoutParams(-1, -2));
        settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.VERTICAL);
        settings.setVisibility(state != null && state.getBoolean("settings_expanded") ? View.VISIBLE : View.GONE);
        settingsCard.addView(settings, new LinearLayout.LayoutParams(-1, -2));
        settingsToggle.setText(settings.getVisibility() == View.VISIBLE
                ? R.string.home_settings_hide : R.string.home_settings_show);
        settingsToggle.setOnClickListener(view -> {
            boolean expand = settings.getVisibility() != View.VISIBLE;
            settings.setVisibility(expand ? View.VISIBLE : View.GONE);
            settingsToggle.setText(expand ? R.string.home_settings_hide : R.string.home_settings_show);
        });
        settings.addView(heading(R.string.controls, 17));
        settings.addView(label(getString(R.string.accessibility_hint), 15, MUTED, false));
        Button setup = action(getString(R.string.accessibility_button), MINT, INK);
        LinearLayout.LayoutParams setupSize = new LinearLayout.LayoutParams(-1, -2);
        setupSize.topMargin = dp(12);
        settings.addView(setup, setupSize);
        setup.setOnClickListener(view -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        Button health = action(getString(R.string.health_setup), MINT, INK);
        settings.addView(health, new LinearLayout.LayoutParams(setupSize));
        health.setOnClickListener(view -> startActivity(new Intent(this, HealthActivity.class)));
        Button blocked = action(getString(R.string.blocked_apps), MINT, INK);
        settings.addView(blocked, new LinearLayout.LayoutParams(setupSize));
        blocked.setOnClickListener(view -> chooseBlockedApps());
        Button read = action(getString(R.string.reader_file), MINT, INK);
        settings.addView(read, new LinearLayout.LayoutParams(setupSize));
        read.setOnClickListener(view -> ReaderActivity.run(this, "read file", status::setText));
        Button messages = action(getString(R.string.reader_messages), MINT, INK);
        settings.addView(messages, new LinearLayout.LayoutParams(setupSize));
        messages.setOnClickListener(view -> ReaderActivity.run(this, "read latest message", status::setText));
        Button calls = action(getString(R.string.call_setup), MINT, INK);
        settings.addView(calls, new LinearLayout.LayoutParams(setupSize));
        calls.setOnClickListener(view -> requestPermissions(new String[]{
                Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE}, 8));
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            Button language = action(getString(R.string.language), MINT, INK);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.topMargin = dp(12);
            settings.addView(language, size);
            language.setOnClickListener(view -> startActivity(new Intent(
                    Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:" + getPackageName()))));
        }
        Button wake = action(getString(R.string.wake_setup), MINT, INK);
        settings.addView(wake, new LinearLayout.LayoutParams(setupSize));
        wake.setOnClickListener(view -> configureWake());
        screenOff = new android.widget.CheckBox(this);
        screenOff.setText(R.string.wake_screen_off_toggle);
        screenOff.setTextColor(INK);
        screenOff.setButtonTintList(ColorStateList.valueOf(ACCENT));
        screenOff.setMinHeight(dp(48));
        settings.addView(screenOff, new LinearLayout.LayoutParams(setupSize));
        screenOff.setOnClickListener(view -> {
            if (screenOff.isChecked()) {
                screenOff.setChecked(false);
                enableScreenOffPending = true;
                configureWake();
            } else {
                enableScreenOffPending = false;
                WakeService.setScreenOffEnabled(this, false);
            }
        });
        var roles = getSystemService(android.app.role.RoleManager.class);
        if (roles.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)) {
            Button assistant = action(getString(R.string.set_default_assistant), MINT, INK);
            settings.addView(assistant, new LinearLayout.LayoutParams(setupSize));
            assistant.setOnClickListener(view -> {
                if (roles.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT)) {
                    status.setText(R.string.default_assistant_active);
                } else {
                    startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT), 4);
                }
            });
        }
        setContentView(scroll);
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("settings_expanded", settings.getVisibility() == View.VISIBLE);
        state.putBoolean("system_voice_launched", systemVoiceLaunched);
        state.putBoolean("enable_screen_off_pending", enableScreenOffPending);
    }

    @Override public Object onRetainNonConfigurationInstance() {
        return systemVoiceLaunched;
    }

    @Override protected void onResume() {
        super.onResume();
        screenOff.setChecked(canStartWake() && WakeService.screenOffEnabled(this));
        startWakeIfReady();
    }

    private boolean canStartWake() {
        return TikTokService.configured(this)
                && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                && (android.os.Build.VERSION.SDK_INT < 33
                    || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED);
    }

    private void startWakeIfReady() {
        if (WakeService.enabled() || !canStartWake()) return;
        try {
            startForegroundService(new Intent(this, WakeService.class));
            status.setText(R.string.wake_waiting);
        } catch (RuntimeException error) {
            status.setText(R.string.wake_failed);
        }
    }

    private void configureWake() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 6);
        } else if (android.os.Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 7);
        } else {
            showWakeSetup();
        }
    }

    private void showWakeSetup() {
        if (TikTokService.configured(this)) {
            finishScreenOffSetup();
            startWakeIfReady();
            if (WakeService.enabled()) status.setText(R.string.wake_waiting);
        } else {
            status.setText(R.string.wake_accessibility);
            if (enableScreenOffPending) {
                startActivityForResult(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), 8);
            } else startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        }
    }

    private void finishScreenOffSetup() {
        if (!enableScreenOffPending) return;
        enableScreenOffPending = false;
        if (canStartWake()) WakeService.setScreenOffEnabled(this, true);
        screenOff.setChecked(canStartWake() && WakeService.screenOffEnabled(this));
    }

    private LinearLayout card(LinearLayout parent, int margin, int color) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(18), dp(18), dp(18));
        card.setBackground(rounded(color));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(margin);
        parent.addView(card, size);
        return card;
    }

    private void addExample(LinearLayout parent, int text) {
        TextView example = label(getString(text), 16, MUTED, false);
        example.setPadding(dp(12), dp(8), dp(12), dp(8));
        example.setBackground(rounded(PAGE));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(8);
        parent.addView(example, size);
    }

    private TextView heading(int text, int size) {
        TextView heading = label(getString(text), size, INK, true);
        heading.setAccessibilityHeading(true);
        return heading;
    }

    private TextView label(String text, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private Button action(String text, int color, int textColor) {
        Button button = new Button(this);
        button.setAllCaps(false);
        button.setText(text);
        button.setTextSize(16);
        button.setTextColor(textColor);
        button.setMinHeight(dp(52));
        button.setPaddingRelative(dp(16), dp(10), dp(16), dp(10));
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x2917604e), rounded(color), null));
        return button;
    }

    private GradientDrawable rounded(int color) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(color);
        background.setCornerRadius(dp(20));
        return background;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        boolean granted = results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            if (code == 6) configureWake();
            if (code == 7) showWakeSetup();
        }
        if (!granted && (code == 6 || code == 7)) {
            enableScreenOffPending = false;
            screenOff.setChecked(false);
            status.setText(code == 7 ? R.string.wake_notification_required : R.string.permission_hint);
        } else if (!granted && results.length > 0 && code == 1) {
            status.setText(R.string.permission_hint);
        }
        if (code == 1 && granted) {
            startListening();
        }
    }

    private boolean usesVietnamese() {
        return "vi".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    private void startListeningWithPermission() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening();
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    private void startSystemVoice() {
        if (systemVoicePending) return;
        TikTokService.dismissWakePanel();
        VoiceInput.closeActive();
        systemVoicePending = true;
        WakeService.pauseForCommand();
        WakeService.whenMicrophoneReleased(status.getHandler(), () -> systemVoicePending,
                this::launchSystemVoice, () -> {
                    finishSystemVoice();
                    status.setText(R.string.voice_busy);
                });
    }

    private void launchSystemVoice() {
        Intent request = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,
                        usesVietnamese() ? "vi-VN" : "en-US")
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, getString(R.string.wake_voice_prompt));
        try {
            startActivityForResult(request, 3);
            systemVoiceLaunched = true;
        } catch (android.content.ActivityNotFoundException | SecurityException error) {
            finishSystemVoice();
            status.setText(R.string.recognizer_missing);
        }
    }

    private void finishSystemVoice() {
        if (!systemVoicePending) return;
        systemVoicePending = false;
        systemVoiceLaunched = false;
        WakeService.resumeWake();
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code == 8) {
            finishScreenOffSetup();
            return;
        }
        if (code == 4) {
            status.setText(result == RESULT_OK ? R.string.default_assistant_active : R.string.default_assistant_declined);
            return;
        }
        if (code != 3) return;
        finishSystemVoice();
        if (result != RESULT_OK || data == null) return;
        String phrase = VoiceInput.firstPhrase(data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS));
        if (phrase == null) {
            status.setText(R.string.no_command);
            return;
        }
        runCommand(phrase);
    }

    private void startListening() {
        if (systemVoicePending) return;
        TikTokService.dismissWakePanel();
        if (voice == null) voice = new VoiceInput(this);
        status.setText(R.string.voice_preparing);
        voice.listen(() -> status.setText(R.string.listening), this::runCommand, status::setText);
    }

    private void runCommand(String phrase) {
        if (ReaderActivity.run(this, phrase, status::setText) || HealthCommands.run(this, phrase, status::setText)
                || ClockCommands.run(this, phrase, status::setText)) return;
        AppCommands.run(this, phrase, status::setText);
    }

    private void chooseBlockedApps() {
        var manager = getPackageManager();
        var launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        var apps = new java.util.TreeMap<String, String>(java.text.Collator.getInstance());
        var packages = new java.util.HashSet<String>();
        for (var result : manager.queryIntentActivities(launcher, 0)) {
            String name = result.activityInfo.packageName;
            if (!name.equals(getPackageName()) && packages.add(name)) {
                String label = result.activityInfo.applicationInfo.loadLabel(manager).toString();
                apps.put(label + " (" + name + ")", name);
            }
        }
        String[] labels = apps.keySet().toArray(new String[0]);
        String[] names = apps.values().toArray(new String[0]);
        var blocked = new java.util.HashSet<>(AppPolicy.blockedApps(this));
        boolean[] checked = new boolean[names.length];
        for (int i = 0; i < names.length; i++) checked[i] = blocked.contains(names[i]);
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.blocked_apps)
                .setMultiChoiceItems(labels, checked, (dialog, index, exclude) -> {
                    if (exclude) blocked.add(names[index]);
                    else blocked.remove(names[index]);
                })
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save_access, (dialog, which) -> AppPolicy.setBlockedApps(this, blocked))
                .show();
    }

    @Override protected void onStop() {
        if (voice != null) {
            voice.close();
            voice = null;
        }
        if (getString(R.string.listening).contentEquals(status.getText())
                || getString(R.string.voice_preparing).contentEquals(status.getText())) {
            status.setText(R.string.ready);
        }
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (!isChangingConfigurations() || !systemVoiceLaunched) finishSystemVoice();
        super.onDestroy();
    }
}

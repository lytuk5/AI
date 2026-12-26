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
import android.widget.CheckBox;
import android.widget.EditText;
import android.app.AlertDialog;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import java.util.concurrent.Future;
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
    private CheckBox screenOff;
    private CheckBox handsFree;
    private final CommandSession conversation = new CommandSession();
    private SpokenFeedback speaker;
    private boolean spoken;
    private TextView networkNote;
    private AlertDialog prompt;
    private Future<?> question;
    private Button cancelQuestion;
    private final Runnable expirePrompt = () -> {
        if (prompt != null) prompt.cancel();
    };
    private boolean enableScreenOffPending;
    private VoiceInput voice;
    private boolean systemVoicePending;
    private boolean systemVoiceLaunched;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        conversation.onInvalidated(expirePrompt);
        AppAccess.initialize(this);
        speaker = new SpokenFeedback(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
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
        layout.setPadding(dp(18), dp(16), dp(18), dp(28));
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

        LinearLayout voiceCard = card(layout, 18, MINT);
        status = label(getString(R.string.ready), 17, INK, true);
        status.setGravity(Gravity.CENTER);
        status.setTextIsSelectable(true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        voiceCard.addView(status, new LinearLayout.LayoutParams(-1, -2));
        cancelQuestion = action(getString(android.R.string.cancel), SURFACE, ACCENT);
        cancelQuestion.setVisibility(View.GONE);
        cancelQuestion.setOnClickListener(view -> cancelAnswer());
        voiceCard.addView(cancelQuestion, new LinearLayout.LayoutParams(-1, -2));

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
        LinearLayout alternatives = new LinearLayout(this);
        LinearLayout.LayoutParams rowSize = new LinearLayout.LayoutParams(-1, -2);
        rowSize.topMargin = dp(10);
        voiceCard.addView(alternatives, rowSize);
        Button type = action(getString(R.string.type_command), SURFACE, ACCENT);
        type.setOnClickListener(view -> input(null, ""));
        alternatives.addView(type, new LinearLayout.LayoutParams(0, -2, 1));
        Button alternateVoice = action(getString(vietnamese ? R.string.offline_short : R.string.system_short),
                SURFACE, ACCENT);
        alternateVoice.setContentDescription(getString(vietnamese ? R.string.offline_voice : R.string.system_voice));
        LinearLayout.LayoutParams altSize = new LinearLayout.LayoutParams(0, -2, 1);
        altSize.setMarginStart(dp(10));
        alternatives.addView(alternateVoice, altSize);
        listen.setOnClickListener(view -> {
            if (vietnamese) startSystemVoice();
            else startListeningWithPermission();
        });
        alternateVoice.setOnClickListener(view -> {
            if (vietnamese) startListeningWithPermission();
            else startSystemVoice();
        });

        networkNote = label("", 13, MUTED, false);
        networkNote.setPadding(0, dp(12), 0, 0);
        updateNetworkNote();
        voiceCard.addView(networkNote);

        LinearLayout examples = new LinearLayout(this);
        examples.setOrientation(LinearLayout.VERTICAL);
        examples.setPadding(dp(18), dp(18), dp(18), dp(18));
        examples.setBackground(rounded(SURFACE));
        examples.addView(heading(R.string.examples, 19));
        addExample(examples, R.string.example_search);
        addExample(examples, R.string.example_time);
        addExample(examples, R.string.example_battery);
        addExample(examples, R.string.example_draft);
        addExample(examples, R.string.example_timer);
        addExample(examples, R.string.example_help);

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
        settings.addView(heading(R.string.wake_setup, 17));
        settings.addView(label(getString(R.string.usage_note), 14, MUTED, false));
        handsFree = checkOption(R.string.wake_toggle);
        settings.addView(handsFree, new LinearLayout.LayoutParams(-1, -2));
        handsFree.setOnClickListener(view -> {
            if (handsFree.isChecked()) {
                handsFree.setChecked(false);
                configureWake();
            } else {
                enableScreenOffPending = false;
                setWakeRequested(false);
                WakeService.setScreenOffEnabled(this, false);
                stopService(new Intent(this, WakeService.class));
                TikTokService.dismissWakePanel();
                updateWakeOptions();
                status.setText(R.string.wake_stopped);
            }
        });
        screenOff = checkOption(R.string.wake_screen_off_toggle);
        settings.addView(screenOff, new LinearLayout.LayoutParams(-1, -2));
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
        settings.addView(heading(R.string.online_title, 17));
        CheckBox online = checkOption(R.string.online_toggle);
        online.setChecked(QuestionSettings.onlineEnabled(this));
        online.setOnClickListener(view -> {
            QuestionSettings.approve(this, online.isChecked());
            updateNetworkNote();
            if (!online.isChecked()) {
                cancelAnswer();
                TikTokService.dismissWakePanel();
            }
        });
        settings.addView(online);
        settings.addView(label(getString(R.string.online_notice, GeminiQuestion.networkLabel()), 14, MUTED, false));
        TextView controls = heading(R.string.controls, 17);
        controls.setPadding(0, dp(18), 0, dp(6));
        settings.addView(controls);
        settings.addView(label(getString(R.string.accessibility_hint), 15, MUTED, false));
        Button setup = action(getString(R.string.accessibility_button), MINT, INK);
        LinearLayout.LayoutParams setupSize = new LinearLayout.LayoutParams(-1, -2);
        setupSize.topMargin = dp(12);
        settings.addView(setup, setupSize);
        setup.setOnClickListener(view -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        Button health = action(getString(R.string.health_setup), MINT, INK);
        settings.addView(health, new LinearLayout.LayoutParams(setupSize));
        health.setOnClickListener(view -> startActivity(new Intent(this, HealthActivity.class)));
        Button blocked = action(getString(R.string.app_access_manage), MINT, INK);
        settings.addView(blocked, new LinearLayout.LayoutParams(setupSize));
        blocked.setOnClickListener(view -> AppAccess.manage(this));
        Button scopes = action(getString(R.string.access_details), MINT, INK);
        settings.addView(scopes, new LinearLayout.LayoutParams(setupSize));
        scopes.setOnClickListener(view -> AppAccess.chooseScope(this));
        Button read = action(getString(R.string.reader_file), MINT, INK);
        settings.addView(read, new LinearLayout.LayoutParams(setupSize));
        read.setOnClickListener(view -> runShortcut(getString(R.string.reader_file)));
        Button messages = action(getString(R.string.reader_messages), MINT, INK);
        settings.addView(messages, new LinearLayout.LayoutParams(setupSize));
        messages.setOnClickListener(view -> runShortcut(getString(R.string.reader_messages)));
        Button calls = action(getString(R.string.call_setup), MINT, INK);
        settings.addView(calls, new LinearLayout.LayoutParams(setupSize));
        calls.setOnClickListener(view -> requestPermissions(new String[]{
                Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE}, 8));
        CallCommands.addSettings(this, settings);
        MessageSms.addSettings(this, settings);
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            Button language = action(getString(R.string.language), MINT, INK);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.topMargin = dp(12);
            settings.addView(language, size);
            language.setOnClickListener(view -> startActivity(new Intent(
                    Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:" + getPackageName()))));
        }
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
        LinearLayout.LayoutParams exampleSize = new LinearLayout.LayoutParams(-1, -2);
        exampleSize.topMargin = dp(16);
        layout.addView(examples, exampleSize);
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
        if (!systemVoicePending && !conversation.waiting()) AppAccess.review(this);
        updateWakeOptions();
        startWakeIfReady();
    }

    @Override public void onWindowFocusChanged(boolean active) {
        super.onWindowFocusChanged(active);
        if (active && handsFree != null) updateWakeOptions();
    }

    private void updateNetworkNote() {
        networkNote.setText(QuestionSettings.onlineEnabled(this) ? getString(R.string.search_info,
                GeminiQuestion.networkLabel()) : getString(R.string.search_off));
    }

    private CheckBox checkOption(int text) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setTextColor(INK);
        box.setButtonTintList(ColorStateList.valueOf(ACCENT));
        box.setMinHeight(dp(48));
        return box;
    }

    private void setWakeRequested(boolean enabled) {
        getSharedPreferences("wake_settings", MODE_PRIVATE).edit().putBoolean("requested", enabled).apply();
    }

    private boolean wakeRequested() {
        return getSharedPreferences("wake_settings", MODE_PRIVATE).getBoolean("requested", false);
    }

    private void updateWakeOptions() {
        boolean enabled = wakeRequested() && canStartWake();
        handsFree.setChecked(enabled);
        screenOff.setChecked(enabled && WakeService.screenOffEnabled(this));
    }

    private boolean canStartWake() {
        return WakeService.hasAccess(this);
    }

    private void startWakeIfReady() {
        if (WakeService.enabled() || !wakeRequested() || !canStartWake()) return;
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
        if (!WakeService.notificationsAllowed(this)) {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            return;
        }
        if (TikTokService.configured(this)) {
            finishScreenOffSetup();
            startWakeIfReady();
            if (WakeService.enabled()) status.setText(R.string.wake_waiting);
        } else {
            status.setText(R.string.wake_accessibility);
            startActivityForResult(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS), 8);
        }
    }

    private void finishScreenOffSetup() {
        if (canStartWake()) {
            setWakeRequested(true);
            if (enableScreenOffPending) WakeService.setScreenOffEnabled(this, true);
        }
        enableScreenOffPending = false;
        updateWakeOptions();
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
        Button example = action(getString(text), PAGE, ACCENT);
        example.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        example.setTypeface(Typeface.DEFAULT);
        example.setMinHeight(dp(48));
        example.setOnClickListener(view -> input(null, getString(text)));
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
        if (MessageSms.permissionResult(this, code)) return;
        if (code == 8) {
            boolean contacts = checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED;
            boolean phone = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
            int message = contacts ? (phone ? R.string.call_allowed : R.string.call_missing_phone)
                    : (phone ? R.string.call_missing_contacts : R.string.contact_call_permission);
            status.setText(message);
            android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show();
            return;
        }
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
        if (systemVoicePending) return;
        conversation.clear();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening();
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    private void startSystemVoice() {
        if (systemVoicePending) return;
        conversation.clear();
        speaker.stop();
        spoken = true;
        cancelAnswer();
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
            if (usesVietnamese()) startListeningWithPermission();
            else status.setText(R.string.recognizer_missing);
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
        conversation.clear();
        speaker.stop();
        spoken = true;
        cancelAnswer();
        TikTokService.dismissWakePanel();
        if (voice != null) voice.close();
        voice = new VoiceInput(this);
        status.setText(R.string.voice_preparing);
        voice.listen(() -> status.setText(R.string.listening), this::runCommand, status::setText);
    }

    private void runShortcut(String phrase) {
        spoken = false;
        conversation.clear();
        VoiceInput.closeActive();
        TikTokService.dismissWakePanel();
        speaker.stop();
        runCommand(phrase);
    }

    private void runCommand(String phrase) {
        cancelAnswer();
        conversation.receive(this, phrase, message -> input(message, ""), this::feedback, this::askQuestion,
                confirmed -> {
                    if (ReaderActivity.run(this, confirmed, this::feedback)
                            || HealthCommands.run(this, confirmed, this::feedback)
                            || ClockCommands.run(this, confirmed, this::feedback)) return;
                    if (YouTubeSearch.searchAndPlay(confirmed) != null) {
                        TikTokService.startSearch(this, confirmed, this::feedback);
                        return;
                    }
                    if (ScreenCommands.handles(confirmed)) feedback(getString(R.string.screen_help));
                    else AppCommands.run(this, confirmed, this::feedback, this::askQuestion);
                });
    }

    private void feedback(String message) {
        status.setText(message);
        if (spoken && !isFinishing() && !isDestroyed()) speaker.say(message, null);
    }

    private void askQuestion(String text) {
        boolean online = GeminiQuestion.usesNetwork(text);
        if (online && !QuestionSettings.onlineEnabled(this)) {
            feedback(getString(R.string.online_disabled));
            return;
        }
        status.setText(online ? R.string.ai_waiting : R.string.local_thinking);
        cancelQuestion.setVisibility(online ? View.VISIBLE : View.GONE);
        question = GeminiQuestion.ask(this, status.getHandler(), text, answer -> {
            question = null;
            cancelQuestion.setVisibility(View.GONE);
            if (WakeService.canHearCommand(this)) feedback(answer);
            else status.setText(R.string.wake_unlock);
        });
    }

    private void cancelAnswer() {
        if (question == null) return;
        question.cancel(true);
        question = null;
        cancelQuestion.setVisibility(View.GONE);
        status.setText(R.string.command_cancelled);
    }

    private void input(String followUp, String initial) {
        if (isFinishing() || isDestroyed() || systemVoicePending) return;
        if (followUp == null) {
            conversation.clear();
            spoken = false;
        }
        speaker.stop();
        boolean confirming = conversation.confirming();
        cancelAnswer();
        TikTokService.dismissWakePanel();
        VoiceInput.closeActive();
        status.setText(R.string.ready);
        EditText editor = new EditText(this);
        editor.setSingleLine();
        editor.setSaveEnabled(false);
        editor.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        editor.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editor.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        editor.setHint(followUp == null ? R.string.input_hint : R.string.reply_hint);
        editor.setText(initial);
        editor.setSelection(initial.length());
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(followUp == null ? R.string.type_command : R.string.app_name)
                .setMessage(followUp)
                .setView(confirming ? null : editor)
                .setPositiveButton(confirming ? R.string.action_yes : R.string.run_command, (d, which) -> {
                    speaker.stop();
                    VoiceInput.closeActive();
                    runCommand(confirming ? "confirm" : editor.getText().toString().trim());
                })
                .setNegativeButton(android.R.string.cancel, (d, which) -> d.cancel())
                .setOnCancelListener(d -> {
                    speaker.stop();
                    VoiceInput.closeActive();
                    conversation.clear();
                    status.setText(R.string.command_cancelled);
                }).create();
        prompt = dialog;
        WakeService.pauseForCommand();
        dialog.setOnDismissListener(d -> {
            WakeService.resumeWake();
            if (prompt == dialog) {
                prompt = null;
                status.removeCallbacks(expirePrompt);
            }
        });
        status.removeCallbacks(expirePrompt);
        if (followUp != null) status.postDelayed(expirePrompt, conversation.promptTimeout());
        editor.setOnEditorActionListener((v, action, event) -> {
            if (action != EditorInfo.IME_ACTION_DONE) return false;
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            return true;
        });
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (!confirming && !spoken) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            editor.requestFocus();
        }
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        if (followUp != null && spoken) {
            speaker.say(followUp, () -> {
                if (dialog != prompt || !dialog.isShowing()) return;
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
                voice = new VoiceInput(this, false);
                voice.listenInPanel(() -> dialog.setTitle(R.string.listening), null, answer -> {
                    if (dialog != prompt || !dialog.isShowing()) return;
                    dialog.dismiss();
                    runCommand(answer);
                }, error -> {
                    if (prompt == dialog && dialog.isShowing()) dialog.setTitle(R.string.app_name);
                });
            });
        }
    }

    @Override protected void onStop() {
        speaker.stop();
        cancelAnswer();
        conversation.clear();
        if (prompt != null) prompt.dismiss();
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
        speaker.destroy();
        super.onDestroy();
    }
}

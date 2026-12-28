package vn.jovi.assistant;

import android.Manifest;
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
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.app.AlertDialog;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import java.util.concurrent.Future;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class MainActivity extends androidx.activity.ComponentActivity {
    private static final int INK = 0xff172d29;
    private static final int MUTED = 0xff405953;
    private static final int ACCENT = 0xff17604e;
    private static final int PAGE = 0xfff4f8f6;
    private static final int SURFACE = 0xffffffff;
    private static final int MINT = 0xffe0f0e8;

    private LinearLayout settings;
    private PrivateGate gate;

    private HomeModel model;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private String shortcut;
    private LinearLayout settingsCard;
    private Button settingsToggle;
    private boolean accepting;
    void notice(int id) {
        model.notice(getString(id), id == R.string.listening || id == R.string.voice_preparing ? "listening" : "idle");
    }
    void notice(String text) { model.notice(text,"idle"); }
    private CheckBox screenOff;
    private CheckBox handsFree;
    private final CommandSession conversation = new CommandSession();
    private SpokenFeedback speaker;
    private boolean spoken;
    private AlertDialog prompt;
    private AlertDialog suggestionConsent;
    private AlertDialog networkConsent;
    private CheckBox online;
    private Future<?> question;
    private final Runnable expirePrompt = () -> {
        if (prompt != null) prompt.cancel();
    };
    private boolean enableScreenOffPending;
    private VoiceInput voice;
    private boolean systemVoicePending;
    private boolean systemVoiceLaunched;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        if (PolicyConsent.showIfNeeded(this)) return;
        getWindow().setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(PAGE));
        model = new androidx.lifecycle.ViewModelProvider(this).get(HomeModel.class);
        if (state == null || state.getBoolean("policy_only")) shortcut = getIntent().getAction();
        conversation.onInvalidated(expirePrompt);
        AppAccess.initialize(this);
        speaker = new SpokenFeedback(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (getSharedPreferences("jovi_gemini", MODE_PRIVATE).contains("key")) {
            deleteSharedPreferences("jovi_gemini");
        }
        enableScreenOffPending = state != null && state.getBoolean("enable_screen_off_pending");
        Boolean retainedVoice = (Boolean) getLastCustomNonConfigurationInstance();
        systemVoiceLaunched = retainedVoice != null ? retainedVoice
                : state != null && state.getBoolean("system_voice_launched");
        systemVoicePending = systemVoiceLaunched;
        if (systemVoiceLaunched && retainedVoice == null) WakeService.pauseForCommand();
        settingsCard = new LinearLayout(this);
        settingsCard.setOrientation(LinearLayout.VERTICAL);
        settingsCard.setPadding(dp(14),dp(14),dp(14),dp(14));
        settingsCard.setBackground(rounded(SURFACE));
        settingsToggle = action(getString(R.string.home_settings_show), MINT, INK);
        settingsCard.addView(settingsToggle, new LinearLayout.LayoutParams(-1, -2));
        settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.VERTICAL);
        settings.setVisibility(state != null && state.getBoolean("settings_expanded") ? View.VISIBLE : View.GONE);
        settingsCard.addView(settings, new LinearLayout.LayoutParams(-1, -2));
        settingsToggle.setText(settings.getVisibility() == View.VISIBLE
                ? R.string.home_settings_hide : R.string.home_settings_show);
        gate = new PrivateGate(this, settings, settingsToggle);
        Button policy = action(usesVietnamese() ? "Chính sách và quyền truy cập" : "Policies and permissions", MINT, INK);
        policy.setOnClickListener(v -> startActivity(new Intent(this, PolicyActivity.class)));
        settings.addView(policy, new LinearLayout.LayoutParams(-1, -2));
        Button profile = action(usesVietnamese() ? "Tên, ảnh đại diện và giao diện" : "Name, avatar and theme", MINT, INK);
        profile.setOnClickListener(v -> model.page(4));
        settings.addView(profile, new LinearLayout.LayoutParams(-1,-2));
        Button alias = action(getString(R.string.alias_title), MINT, INK);
        alias.setOnClickListener(v -> WakeAlias.configure(this));
        settings.addView(alias,new LinearLayout.LayoutParams(-1,-2));
        Button storage = action(usesVietnamese() ? "Bộ nhớ và tiết kiệm pin" : "Storage and battery", MINT, INK);
        storage.setOnClickListener(v -> VoiceStorage.show(this));
        settings.addView(storage,new LinearLayout.LayoutParams(-1,-2));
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
                notice(R.string.wake_stopped);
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
        boolean cloud = !BuildConfig.AI_ENDPOINT.isEmpty();
        settings.addView(label(getString(cloud ? R.string.services_proxy : R.string.services_default,
                GeminiQuestion.networkLabel()), 15, INK, false));
        online = checkOption(R.string.online_toggle);
        online.setChecked(QuestionSettings.onlineEnabled(this));
        online.setFilterTouchesWhenObscured(true);
        online.setOnClickListener(view -> {
            if (!online.isChecked()) {
                setLookup(false);
                return;
            }
            // Opt in only after reviewing this provider. Back, rotation and cancel leave it off.
            online.setChecked(false);
            if (!WakeService.canHearCommand(this) || networkConsent != null) return;
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle(R.string.lookup_confirm_title)
                    .setMessage(getString(cloud ? R.string.lookup_proxy : R.string.lookup_public,
                            GeminiQuestion.networkLabel()))
                    .setNegativeButton(R.string.access_decline, null)
                    .setPositiveButton(R.string.lookup_allow, (d, which) -> {
                        if (networkConsent == d && accepting && WakeService.canHearCommand(this)) setLookup(true);
                    }).create();
            networkConsent = dialog;
            dialog.setOnDismissListener(d -> { if (networkConsent == d) networkConsent = null; });
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dialog.show();
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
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
        setup.setOnClickListener(view -> explainAccess(false));
        Button health = action(getString(R.string.health_setup), MINT, INK);
        settings.addView(health, new LinearLayout.LayoutParams(setupSize));
        health.setOnClickListener(view -> startActivity(new Intent(this, HealthActivity.class)));
        Button packs = action(getString(R.string.pack_title), MINT, INK);
        packs.setOnClickListener(view -> VoicePack.choose(this, model::refresh));
        settings.addView(packs, new LinearLayout.LayoutParams(setupSize));
        settings.addView(label(getString(R.string.pack_info), 14, MUTED, false));
        Button nicknames = action(getString(R.string.nickname_title), MINT, INK);
        nicknames.setOnClickListener(view -> AppNicknames.manage(this));
        settings.addView(nicknames, new LinearLayout.LayoutParams(setupSize));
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
        Button contacts = action(getString(R.string.contacts_setup), MINT, INK);
        settings.addView(contacts, new LinearLayout.LayoutParams(setupSize));
        contacts.setOnClickListener(view -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 8));
        Button calls = action(getString(R.string.call_setup), MINT, INK);
        settings.addView(calls, new LinearLayout.LayoutParams(setupSize));
        calls.setOnClickListener(view -> requestPermissions(new String[]{
                Manifest.permission.CALL_PHONE}, 8));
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
                    notice(R.string.default_assistant_active);
                } else {
                    startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT), 4);
                }
            });
        }
        model.refresh();
        getWindow().getDecorView().setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            getWindow().getDecorView().setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        }
        HomeUi.mount(this, model, settingsCard);
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (model == null) return;
        shortcut = intent.getAction();
        handleShortcut();
    }

    void handleShortcut() {
        if (shortcut == null || !model.getState().getValue().getProfile().getReady() || !accepting) return;
        String request = shortcut;
        shortcut = null;
        if (prompt != null || systemVoicePending || !WakeService.canHearCommand(this)) return;
        switch (request) {
            case "vn.jovi.assistant.CHAT" -> model.page(1);
            case "vn.jovi.assistant.TOOLS" -> model.page(2);
            case "vn.jovi.assistant.TYPE" -> input(null,"");
            default -> { }
        }
    }

    void go(int page) {
        if(page != model.getState().getValue().getPage() && !"idle".equals(model.getState().getValue().getMode())) stopTurn();
        if (page == 3 && settings.getVisibility()!=View.VISIBLE) settingsToggle.performClick();
        if (page != 3 && settings.getVisibility()==View.VISIBLE) settingsToggle.performClick();
        model.page(page);
    }

    boolean submit(String phrase) {
        if (!accepting || systemVoicePending || prompt != null || phrase.isBlank() || !WakeService.canHearCommand(this)) return false;
        speaker.stop();
        spoken = false;
        VoiceInput.closeActive();
        TikTokService.dismissWakePanel();
        conversation.startTurn();
        runCommand(phrase.trim());
        return true;
    }

    void stopTurn() {
        if (prompt!=null) prompt.cancel();
        if (voice!=null) voice.close();
        speaker.stop();
        cancelAnswer();
        conversation.clear();
        model.interrupt();
    }

    void readAloud(String message) {
        if (!WakeService.canHearCommand(this)) return;
        stopTurn();
        model.notice(message,"speaking");
        speaker.say(message,model::finishVoice);
    }

    void openAiChat() {
        if (!WakeService.canHearCommand(this)) return;
        stopTurn();
        startActivity(new Intent(this, AiChatActivity.class));
    }

    void openTool(int id) {
        stopTurn();
        switch(id) {
            case 0 -> PlannerActivity.open(this,null);
            case 1 -> startActivity(new Intent(this,StudyActivity.class));
            case 2 -> startActivity(new Intent(this,AutomationActivity.class));
            case 3 -> runShortcut("bedtime");
            case 4 -> startActivity(new Intent(this,HealthActivity.class));
            case 5 -> runShortcut(getString(R.string.reader_file));
            case 6 -> runShortcut(getString(R.string.reader_messages));
            case 7 -> model.page(6);
            case 8 -> ConversationActivity.open(this, "SUMMARY");
            default -> { }
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        if (model == null) {
            state.putBoolean("policy_only", true);
            return;
        }
        state.putBoolean("settings_expanded", settings.getVisibility() == View.VISIBLE);
        state.putBoolean("system_voice_launched", systemVoiceLaunched);
        state.putBoolean("enable_screen_off_pending", enableScreenOffPending);
    }

    @Override public Object onRetainCustomNonConfigurationInstance() {
        return systemVoiceLaunched;
    }

    @Override protected void onResume() {
        super.onResume();
        if (model == null) return;
        accepting = true;
        gate.resume();
        online.setChecked(QuestionSettings.onlineEnabled(this));
        model.refresh();
        handleShortcut();
        if (!systemVoicePending && !conversation.waiting()) AppAccess.review(this);
        updateWakeOptions();
        startWakeIfReady();
    }

    @Override public void onWindowFocusChanged(boolean active) {
        super.onWindowFocusChanged(active);
        if (active && handsFree != null) updateWakeOptions();
    }


    private CheckBox checkOption(int text) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setFilterTouchesWhenObscured(true);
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

    void updateWakeOptions() {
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
            notice(R.string.wake_waiting);
        } catch (RuntimeException error) {
            notice(R.string.wake_failed);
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
            if (WakeService.enabled()) notice(R.string.wake_waiting);
        } else {
            notice(R.string.wake_accessibility);
            explainAccess(true);
        }
    }

    private void explainAccess(boolean forWake) {
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.accessibility_service)
                .setMessage(R.string.access_disclosure)
                .setNegativeButton(R.string.access_decline, (d, w) -> enableScreenOffPending = false)
                .setOnCancelListener(d -> enableScreenOffPending = false)
                .setPositiveButton(R.string.access_continue, (d, w) -> {
                    Intent settingsIntent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS);
                    if (forWake) startActivityForResult(settingsIntent, 8);
                    else startActivity(settingsIntent);
                }).show();
    }

    private void finishScreenOffSetup() {
        if (canStartWake()) {
            setWakeRequested(true);
            if (enableScreenOffPending) WakeService.setScreenOffEnabled(this, true);
        }
        enableScreenOffPending = false;
        updateWakeOptions();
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
            notice(message);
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
            notice(code == 7 ? R.string.wake_notification_required : R.string.permission_hint);
        } else if (!granted && results.length > 0 && code == 1) {
            notice(R.string.permission_hint);
        }
        if (code == 1 && granted) {
            startListening();
        }
    }

    private boolean usesVietnamese() {
        return "vi".equals(getResources().getConfiguration().getLocales().get(0).getLanguage());
    }

    void startListeningWithPermission() {
        if (systemVoicePending) return;
        conversation.startTurn();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            startListening();
        } else {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
        }
    }

    void startSystemVoice() {
        if (systemVoicePending) return;
        conversation.startTurn();
        speaker.stop();
        spoken = true;
        cancelAnswer();
        TikTokService.dismissWakePanel();
        VoiceInput.closeActive();
        systemVoicePending = true;
        WakeService.pauseForCommand();
        WakeService.whenMicrophoneReleased(main, () -> systemVoicePending,
                this::launchSystemVoice, () -> {
                    finishSystemVoice();
                    notice(R.string.voice_busy);
                });
    }

    private void launchSystemVoice() {
        Intent request = new Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE,
                        VoicePack.selected(this).tag)
                .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, getString(R.string.wake_voice_prompt));
        try {
            startActivityForResult(request, 3);
            systemVoiceLaunched = true;
        } catch (android.content.ActivityNotFoundException | SecurityException error) {
            finishSystemVoice();
            startListeningWithPermission();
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
            notice(result == RESULT_OK ? R.string.default_assistant_active : R.string.default_assistant_declined);
            return;
        }
        if (code != 3) return;
        finishSystemVoice();
        if (result != RESULT_OK || data == null) return;
        String phrase = VoiceInput.firstPhrase(data.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS));
        if (phrase == null) {
            notice(R.string.no_command);
            return;
        }
        // Results arrive before onResume. Deliver once while the activity is active.
        main.post(() -> {
            if (accepting && !isDestroyed() && !isFinishing() && !systemVoicePending && prompt == null)
                runCommand(phrase);
        });
    }

    private void startListening() {
        if (systemVoicePending) return;
        conversation.startTurn();
        speaker.stop();
        spoken = true;
        cancelAnswer();
        TikTokService.dismissWakePanel();
        if (voice != null) voice.close();
        voice = new VoiceInput(this);
        notice(R.string.voice_preparing);
        voice.listen(() -> notice(R.string.listening), this::runCommand, this::notice);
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
        if (!WakeService.canHearCommand(this)) { conversation.clear(); notice(R.string.wake_unlock); return; }
        if (!conversation.waiting()) model.heard(phrase);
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

    void recall(String query) {
        spoken = false; // Archived answers are displayed only, never automatically spoken.
        feedback(model.recall(query));
    }

    private void feedback(String message) { answer(message,false); }

    private void answer(String message,boolean save) {
        if (isFinishing() || isDestroyed() || !accepting) return;
        model.answer(message, spoken,save);
        if (spoken) speaker.say(message, model::finishVoice);
    }

    private void setLookup(boolean enabled) {
        QuestionSettings.approve(this, enabled);
        online.setChecked(QuestionSettings.onlineEnabled(this));
        model.refresh();
        if (!online.isChecked()) {
            conversation.clear();
            cancelAnswer();
            speaker.stop();
            TikTokService.dismissWakePanel();
        }
    }

    private void askQuestion(String text) {
        boolean online = GeminiQuestion.usesNetwork(text);
        if (online && !QuestionSettings.onlineEnabled(this)) {
            feedback(getString(R.string.online_disabled));
            return;
        }
        model.notice(getString(online ? R.string.ai_waiting : R.string.local_thinking),"thinking");
        question = GeminiQuestion.ask(this, main, text, answer -> {
            question = null;
            if (WakeService.canHearCommand(this)) answer(answer.text(), online && answer.archivable() && QuestionSettings.onlineEnabled(this));
            else notice(R.string.wake_unlock);
        });
    }

    private void cancelAnswer() {
        if (question == null) return;
        question.cancel(true);
        question = null;
        notice(R.string.command_cancelled);
    }

    private void offerSuggestion(AlertDialog owner, EditText editor, boolean cloud) {
        if (!accepting || prompt != owner || !owner.isShowing() || suggestionConsent != null
                || question != null || !WakeService.canHearCommand(this)) return;
        String draft = editor.getText().toString();
        String text = draft.trim();
        if (!cloud) {
            applySuggestion(editor, LocalSuggestion.match(text, usesVietnamese()));
            return;
        }
        if (!QuestionSettings.onlineEnabled(this) || !IntentSuggestion.allowed(text)) {
            editor.setError(getString(QuestionSettings.onlineEnabled(this)
                    ? R.string.local_not_sent : R.string.ai_disabled_hint));
            return;
        }
        AlertDialog consent = new AlertDialog.Builder(this)
                .setTitle(R.string.ai_preview)
                .setMessage(getString(R.string.ai_scope) + "\n\n"
                        + getString(R.string.ai_review, GeminiQuestion.networkLabel(), text))
                .setPositiveButton(R.string.ai_confirm_send, (dialog, which) -> {
                    if (!accepting || prompt != owner || suggestionConsent != dialog || !owner.isShowing()
                            || !suggestionConsent.isShowing() || question != null
                            || !QuestionSettings.onlineEnabled(this) || !WakeService.canHearCommand(this)
                            || !draft.contentEquals(editor.getText())) return;
                    Button suggest = owner.getButton(AlertDialog.BUTTON_NEUTRAL);
                    suggest.setEnabled(false);
                    owner.setTitle(R.string.ai_waiting);
                    question = IntentSuggestion.fetch(this, text, usesVietnamese(), proposed -> {
                        if (prompt != owner || !owner.isShowing()) return;
                        question = null;
                        owner.setTitle(R.string.type_command);
                        suggest.setEnabled(!editor.getText().toString().trim().isEmpty());
                        if (!draft.contentEquals(editor.getText())) return;
                        if (WakeService.canHearCommand(this) && QuestionSettings.onlineEnabled(this)) {
                            applySuggestion(editor, proposed);
                        }
                    });
                })
                .setNegativeButton(android.R.string.cancel, null).create();
        // The editor remains the active prompt. Declining or timing out never discards the draft.
        suggestionConsent = consent;
        Runnable timeout = consent::cancel;
        consent.setOnDismissListener(dialog -> {
            main.removeCallbacks(timeout);
            if (suggestionConsent == consent) suggestionConsent = null;
        });
        main.postDelayed(timeout, 45_000L);
        consent.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        consent.show();
        consent.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
    }

    private void applySuggestion(EditText editor, String proposed) {
        if (proposed == null) {
            editor.setError(getString(R.string.ai_decline));
            editor.requestFocus();
            return;
        }
        editor.setError(null);
        editor.setText(proposed);
        editor.setSelection(proposed.length());
    }

    void input(String followUp, String initial) {
        if (!accepting || isFinishing() || isDestroyed() || systemVoicePending || prompt != null) return;
        if (followUp == null) {
            conversation.startTurn();
            spoken = false;
        }
        speaker.stop();
        boolean confirming = conversation.confirming();
        cancelAnswer();
        TikTokService.dismissWakePanel();
        VoiceInput.closeActive();
        model.notice("", "idle");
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
                .setTitle(followUp == null ? getString(R.string.type_command) : AssistantProfile.name(this))
                .setMessage(followUp)
                .setView(confirming ? null : editor)
                .setPositiveButton(confirming ? R.string.action_yes : R.string.run_command, null)
                .setNegativeButton(android.R.string.cancel, null)
                .setOnCancelListener(d -> {
                    if (prompt != d || !accepting) return;
                    cancelAnswer();
                    speaker.stop();
                    VoiceInput.closeActive();
                    conversation.clear();
                    notice(R.string.command_cancelled);
                }).create();
        prompt = dialog;
        WakeService.pauseForCommand();
        boolean cloud = followUp == null && !IntentSuggestion.endpoint(BuildConfig.AI_ENDPOINT).isEmpty()
                && QuestionSettings.onlineEnabled(this);
        if (followUp == null) {
            dialog.setButton(AlertDialog.BUTTON_NEUTRAL, getString(cloud ? R.string.ai_suggest : R.string.local_suggest),
                    (android.content.DialogInterface.OnClickListener) null);
        }
        dialog.setOnDismissListener(d -> {
            WakeService.resumeWake();
            if (prompt == dialog) {
                prompt = null;
                main.removeCallbacks(expirePrompt);
            }
        });
        main.removeCallbacks(expirePrompt);
        if (followUp != null) main.postDelayed(expirePrompt, conversation.promptTimeout());
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        if (!confirming && !spoken) {
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            editor.requestFocus();
        }
        dialog.show();
        // AlertDialog normally queues the click and dismissal separately. Claim the
        // turn synchronously before dispatch can open a new confirmation dialog.
        PromptSubmission submission = new PromptSubmission();
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> dialog.cancel());
        Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        positive.setFilterTouchesWhenObscured(true);
        java.util.function.Consumer<String> send = phrase -> {
            boolean active = accepting && !isFinishing() && !isDestroyed() && !systemVoicePending
                    && prompt == dialog && dialog.isShowing() && suggestionConsent == null
                    && dialog.getWindow().getDecorView().hasWindowFocus();
            if (!submission.claim(active, phrase)) return;
            positive.setEnabled(false);
            main.removeCallbacks(expirePrompt);
            prompt = null;
            dialog.dismiss();
            speaker.stop();
            VoiceInput.closeActive();
            runCommand(phrase);
        };
        positive.setOnClickListener(v -> send.accept(confirming ? "confirm" : editor.getText().toString().trim()));
        Button suggest = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (followUp == null) {
            // Install after show() so Android does not dismiss the editor on a failed match.
            suggest.setFilterTouchesWhenObscured(true);
            suggest.setOnClickListener(v -> offerSuggestion(dialog, editor, cloud));
            suggest.setEnabled(!initial.isBlank());
        }
        if (!confirming) {
            positive.setEnabled(!initial.isBlank());
            submission.bind(editor, positive, EditorInfo.IME_ACTION_DONE);
            editor.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (prompt != dialog || !dialog.isShowing()) return;
                    positive.setEnabled(!s.toString().isBlank());
                    if (followUp != null) return;
                    if (question != null) {
                        cancelAnswer();
                        dialog.setTitle(R.string.type_command);
                    }
                    editor.setError(null);
                    suggest.setEnabled(positive.isEnabled());
                }
                @Override public void afterTextChanged(android.text.Editable s) {}
            });
        }
        if (followUp != null && spoken) {
            speaker.say(followUp, () -> {
                if (dialog != prompt || !dialog.isShowing()) return;
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
                voice = new VoiceInput(this, false);
                // Keep follow-up answers on the same offline path as the in-app microphone.
                voice.listen(() -> dialog.setTitle(R.string.listening), send, error -> {
                    if (prompt == dialog && dialog.isShowing()) dialog.setTitle(AssistantProfile.name(this));
                });
            });
        }
    }

    @Override protected void onStop() {
        if (model == null) { super.onStop(); return; }
        speaker.stop();
        cancelAnswer();
        accepting = false;
        gate.stop();
        if (model.getState().getValue().getPage()==4 && settings.getVisibility()!=View.VISIBLE) model.page(3);
        if (!isChangingConfigurations()) model.forgetSession();
        else model.interrupt();
        if (systemVoiceLaunched && WakeService.canHearCommand(this)) conversation.startTurn();
        else conversation.clear();
        if (networkConsent != null) networkConsent.dismiss();
        if (suggestionConsent != null) suggestionConsent.dismiss();
        if (prompt != null) prompt.dismiss();
        if (voice != null) {
            voice.close();
            voice = null;
        }
        model.notice("", "idle");
        super.onStop();
    }

    @Override protected void onDestroy() {
        if (model == null) { super.onDestroy(); return; }
        if (!isChangingConfigurations() || !systemVoiceLaunched) finishSystemVoice();
        main.removeCallbacksAndMessages(null);
        gate.destroy();
        speaker.destroy();
        super.onDestroy();
    }
}

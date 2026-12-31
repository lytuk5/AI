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
    private static final int PAGE = 0xfff4f8f6;

    private LinearLayout settings;
    private PrivateGate gate;

    private HomeModel model;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private String shortcut;
    private LinearLayout settingsCard;
    private Button settingsToggle;
    private boolean accepting;
    void notice(int id) {
        model.notice(getString(id), id == R.string.voice_preparing ? "preparing" :
                id == R.string.listening ? "listening" : "idle");
    }
    void notice(String text) { model.notice(text,"idle"); }
    private CheckBox screenOff;
    private CheckBox handsFree;
    private TextView wakeStatus;
    private Button responseSettings;
    private CheckBox reviewVoice;
    private static final String REVIEW_VOICE = "review_main_voice";
    private final Runnable refreshWake = this::updateWakeOptions;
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
    private boolean awaitingNotificationSettings;
    private boolean awaitingWakePacks;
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
        awaitingNotificationSettings = state != null && state.getBoolean("awaiting_wake_notifications");
        awaitingWakePacks = state != null && state.getBoolean("awaiting_wake_packs");
        Boolean retainedVoice = (Boolean) getLastCustomNonConfigurationInstance();
        systemVoiceLaunched = retainedVoice != null ? retainedVoice
                : state != null && state.getBoolean("system_voice_launched");
        systemVoicePending = systemVoiceLaunched;
        if (systemVoiceLaunched && retainedVoice == null) WakeService.pauseForCommand();
        settingsCard = new LinearLayout(this);
        settingsCard.setOrientation(LinearLayout.VERTICAL);
        settingsToggle = action(getString(R.string.home_settings_show));
        settingsCard.addView(settingsToggle, new LinearLayout.LayoutParams(-1, -2));
        settings = new LinearLayout(this);
        settings.setOrientation(LinearLayout.VERTICAL);
        settings.setVisibility(state != null && state.getBoolean("settings_expanded") ? View.VISIBLE : View.GONE);
        settingsCard.addView(settings, new LinearLayout.LayoutParams(-1, -2));
        settingsToggle.setText(settings.getVisibility() == View.VISIBLE
                ? R.string.home_settings_hide : R.string.home_settings_show);
        gate = new PrivateGate(this, settings, settingsToggle);

        LinearLayout wake = section(R.string.wake_setup);
        wakeStatus = label("");
        wakeStatus.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        wakeStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        wake.addView(wakeStatus);
        responseSettings = action(getString(R.string.wake_response_settings));
        responseSettings.setVisibility(View.GONE);
        responseSettings.setOnClickListener(view -> {
            try {
                startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                        .putExtra(Settings.EXTRA_CHANNEL_ID, WakeService.RESPONSE_CHANNEL));
            } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
                notice(R.string.wake_response_blocked);
            }
        });
        wake.addView(responseSettings, new LinearLayout.LayoutParams(-1, -2));
        handsFree = checkOption(R.string.wake_toggle);
        wake.addView(handsFree, new LinearLayout.LayoutParams(-1, -2));
        handsFree.setOnClickListener(view -> changeBackgroundWake(handsFree.isChecked()));
        screenOff = checkOption(R.string.wake_screen_off_toggle);
        wake.addView(screenOff, new LinearLayout.LayoutParams(-1, -2));
        screenOff.setOnClickListener(view -> {
            if (screenOff.isChecked()) {
                screenOff.setChecked(false);
                enableScreenOffPending = true;
                configureWake();
            } else {
                enableScreenOffPending = false;
                WakeService.setScreenOffEnabled(this, false);
                updateWakeOptions();
            }
        });
        Button panel = action(getString(R.string.wake_overlay_setup));
        panel.setOnClickListener(v -> explainAccess());
        wake.addView(panel, new LinearLayout.LayoutParams(-1, -2));
        wake.addView(label(getString(R.string.usage_note)));
        wake.addView(label(getString(R.string.wake_power_hint)));
        Button batteryInfo = action(getString(R.string.wake_power_settings));
        batteryInfo.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", getPackageName(), null)));
            } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
                notice(R.string.wake_power_hint);
            }
        });
        wake.addView(batteryInfo, new LinearLayout.LayoutParams(-1, -2));
        Button alias = action(getString(R.string.alias_title));
        alias.setOnClickListener(v -> WakeAlias.configure(this));
        wake.addView(alias, new LinearLayout.LayoutParams(-1, -2));
        if (android.os.Process.is64Bit()) {
            CheckBox together = checkOption(R.string.one_breath_with_apps);
            together.setChecked(WakeQuery.requested(this));
            together.setFilterTouchesWhenObscured(true);
            together.setOnClickListener(v -> {
                WakeQuery.setEnabled(this, together.isChecked());
                if (!together.isChecked()) TikTokService.dismissWakePanel();
            });
            wake.addView(together);
            wake.addView(label(getString(R.string.one_breath_details_with_apps)));
        }
        CheckBox ongoing = checkOption(R.string.follow_on);
        ongoing.setChecked(PanelFollowUp.enabled(this));
        ongoing.setFilterTouchesWhenObscured(true);
        ongoing.setOnClickListener(v -> {
            PanelFollowUp.setEnabled(this, ongoing.isChecked());
            if (!ongoing.isChecked()) TikTokService.dismissWakePanel();
        });
        wake.addView(ongoing);
        wake.addView(label(getString(R.string.follow_details)));
        CheckBox interrupt = checkOption(R.string.voice_interrupt_title);
        interrupt.setChecked(PanelInterrupt.enabled(this));
        interrupt.setFilterTouchesWhenObscured(true);
        interrupt.setOnClickListener(v -> {
            PanelInterrupt.setEnabled(this, interrupt.isChecked());
            TikTokService.dismissWakePanel();
        });
        wake.addView(interrupt);
        wake.addView(label(getString(R.string.voice_interrupt_hint)));
        CheckBox changeRequest = checkOption(R.string.voice_change_title);
        PanelInterrupt.bindCorrections(this, changeRequest, ongoing, interrupt);
        wake.addView(changeRequest);
        wake.addView(label(getString(R.string.voice_change_hint)));

        LinearLayout recognition = section(R.string.voice_options);
        Button pause = action("");
        CommandPause.bind(this, pause);
        recognition.addView(pause, new LinearLayout.LayoutParams(-1, -2));
        recognition.addView(label(getString(R.string.pause_info)));
        reviewVoice = checkOption(R.string.review_main_voice);
        recognition.addView(reviewVoice, new LinearLayout.LayoutParams(-1, -2));
        var speechPrefs = getSharedPreferences("speech_pack", MODE_PRIVATE);
        reviewVoice.setChecked(speechPrefs.getBoolean(REVIEW_VOICE, false));
        reviewVoice.setOnClickListener(v ->
                speechPrefs.edit().putBoolean(REVIEW_VOICE, reviewVoice.isChecked()).apply());
        SpeechCorrections.addSettings(this, recognition);
        Button packs = action(getString(R.string.pack_title));
        packs.setOnClickListener(view -> VoicePack.choose(this, model::refresh));
        recognition.addView(packs, new LinearLayout.LayoutParams(-1, -2));
        recognition.addView(label(getString(BuildConfig.MINI ? R.string.mini_pack_info : R.string.pack_info)));
        if (BuildConfig.MINI) {
            Button manage = action(getString(R.string.mini_manage));
            manage.setOnClickListener(view -> VoiceImportActivity.open(this, true));
            recognition.addView(manage, new LinearLayout.LayoutParams(-1, -2));
        }

        LinearLayout lookup = section(R.string.online_title);
        boolean cloud = !BuildConfig.AI_ENDPOINT.isEmpty();
        lookup.addView(label(getString(cloud ? R.string.services_proxy : R.string.services_default,
                GeminiQuestion.networkLabel())));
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
        lookup.addView(online);
        lookup.addView(label(getString(R.string.online_notice, GeminiQuestion.networkLabel())));

        LinearLayout controls = section(R.string.controls);
        controls.addView(label(getString(R.string.accessibility_hint)));
        Button setup = action(getString(R.string.accessibility_button));
        LinearLayout.LayoutParams setupSize = new LinearLayout.LayoutParams(-1, -2);
        setupSize.topMargin = dp(12);
        controls.addView(setup, setupSize);
        setup.setOnClickListener(view -> explainAccess());
        Button health = action(getString(R.string.health_setup));
        controls.addView(health, new LinearLayout.LayoutParams(setupSize));
        health.setOnClickListener(view -> startActivity(new Intent(this, HealthActivity.class)));
        Button nicknames = action(getString(R.string.nickname_title));
        nicknames.setOnClickListener(view -> AppNicknames.manage(this));
        controls.addView(nicknames, new LinearLayout.LayoutParams(setupSize));
        Button blocked = action(getString(R.string.app_access_manage));
        controls.addView(blocked, new LinearLayout.LayoutParams(setupSize));
        blocked.setOnClickListener(view -> AppAccess.manage(this));
        Button scopes = action(getString(R.string.access_details));
        controls.addView(scopes, new LinearLayout.LayoutParams(setupSize));
        scopes.setOnClickListener(view -> AppAccess.chooseScope(this));
        Button read = action(getString(R.string.reader_file));
        controls.addView(read, new LinearLayout.LayoutParams(setupSize));
        read.setOnClickListener(view -> runShortcut(getString(R.string.reader_file)));
        Button messages = action(getString(R.string.reader_messages));
        controls.addView(messages, new LinearLayout.LayoutParams(setupSize));
        messages.setOnClickListener(view -> runShortcut(getString(R.string.reader_messages)));

        LinearLayout communication = section(R.string.settings_communication);
        Button contacts = action(getString(R.string.contacts_setup));
        communication.addView(contacts, new LinearLayout.LayoutParams(setupSize));
        contacts.setOnClickListener(view -> requestPermissions(new String[]{Manifest.permission.READ_CONTACTS}, 8));
        Button calls = action(getString(R.string.call_setup));
        communication.addView(calls, new LinearLayout.LayoutParams(setupSize));
        calls.setOnClickListener(view -> requestPermissions(new String[]{
                Manifest.permission.CALL_PHONE}, 8));
        CallCommands.addSettings(this, communication);
        MessageSms.addSettings(this, communication);

        LinearLayout preferences = section(R.string.settings_personal);
        Button profile = action(getString(R.string.settings_profile));
        profile.setOnClickListener(v -> model.page(4));
        preferences.addView(profile, new LinearLayout.LayoutParams(-1, -2));
        Button storage = action(getString(R.string.settings_storage));
        storage.setOnClickListener(v -> VoiceStorage.show(this));
        preferences.addView(storage, new LinearLayout.LayoutParams(-1, -2));
        Button policy = action(getString(R.string.settings_policy));
        policy.setOnClickListener(v -> startActivity(new Intent(this, PolicyActivity.class)));
        preferences.addView(policy, new LinearLayout.LayoutParams(-1, -2));
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            Button language = action(getString(R.string.language));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
            size.topMargin = dp(12);
            preferences.addView(language, size);
            language.setOnClickListener(view -> startActivity(new Intent(
                    Settings.ACTION_APP_LOCALE_SETTINGS, Uri.parse("package:" + getPackageName()))));
        }
        var roles = getSystemService(android.app.role.RoleManager.class);
        if (roles.isRoleAvailable(android.app.role.RoleManager.ROLE_ASSISTANT)) {
            Button assistant = action(getString(R.string.set_default_assistant));
            preferences.addView(assistant, new LinearLayout.LayoutParams(setupSize));
            assistant.setOnClickListener(view -> {
                if (roles.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT)) {
                    notice(R.string.default_assistant_active);
                } else {
                    startActivityForResult(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_ASSISTANT), 4);
                }
            });
        }
        prepareRows(settings);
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
        if (WakeService.ACTION_COMMAND.equals(shortcut) && !hasWindowFocus()) return;
        String request = shortcut;
        shortcut = null;
        if (prompt != null || systemVoicePending || !WakeService.canHearCommand(this)) return;
        switch (request) {
            case WakeService.ACTION_COMMAND -> {
                // The launcher Activity is exported. Only an unexpired one-use notification may open the mic.
                if (WakeService.consumeCommand(getIntent())) {
                    go(0);
                    startListeningWithPermission();
                }
            }
            case "vn.jovi.assistant.CHAT" -> model.page(1);
            case "vn.jovi.assistant.TOOLS" -> model.page(2);
            case "vn.jovi.assistant.TYPE" -> input(null,"");
            default -> { }
        }
    }

    void editAssistantName() {
        stopTurn();
        gate.openProfile(() -> model.page(4));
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
        if (!WakeService.canUseText(this)) return;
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
        state.putBoolean("awaiting_wake_notifications", awaitingNotificationSettings);
        state.putBoolean("awaiting_wake_packs", awaitingWakePacks);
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
        if (!WakeService.ACTION_COMMAND.equals(shortcut) && !systemVoicePending && !conversation.waiting()
                && !VoiceInput.inUse()) AppAccess.review(this);
        if (awaitingWakePacks) {
            awaitingWakePacks = false;
            // Only resume the explicit opt-in that opened the pack picker.
            if (WakeService.packsAvailable(this)) configureWake();
            else {
                enableScreenOffPending = false;
                notice(R.string.mini_pack_required);
            }
        } else if (awaitingNotificationSettings) {
            awaitingNotificationSettings = false;
            finishScreenOffSetup();
        }
        updateWakeOptions();
        startWakeIfReady();
    }

    @Override public void onWindowFocusChanged(boolean active) {
        super.onWindowFocusChanged(active);
        if (active && handsFree != null) {
            updateWakeOptions();
            if (WakeService.ACTION_COMMAND.equals(shortcut)) handleShortcut();
        }
    }


    private CheckBox checkOption(int text) {
        CheckBox box = new CheckBox(this);
        box.setText(text);
        box.setFilterTouchesWhenObscured(true);
        box.setMinHeight(dp(48));
        return box;
    }

    private void setWakeRequested(boolean enabled) {
        getSharedPreferences("wake_settings", MODE_PRIVATE).edit().putBoolean("requested", enabled).apply();
    }

    private boolean wakeRequested() {
        return WakeService.requested(this);
    }

    void updateWakeOptions() {
        boolean requested = wakeRequested();
        boolean allowed = requested && canStartWake();
        boolean running = allowed && WakeService.enabled();
        // Even if Android revoked access, keep the saved opt-in visible and revocable.
        handsFree.setChecked(requested);
        screenOff.setChecked(requested && WakeService.screenOffEnabled(this));
        String name = WakeAlias.selected(this).isEmpty() ? "Jovi" : AssistantProfile.name(this);
        int status = !requested ? R.string.wake_inactive :
                !running && !WakeService.packsAvailable(this) ? R.string.mini_pack_required : !allowed ? R.string.wake_needs_access :
                WakeService.homeStatus(this);
        responseSettings.setVisibility(status == R.string.wake_response_blocked ? View.VISIBLE : View.GONE);
        String label = wakeLabel(status, name);
        if (!label.contentEquals(wakeStatus.getText())) wakeStatus.setText(label);
        model.wakeState(name, status);
        main.removeCallbacks(refreshWake);
        if (accepting && requested) {
            int delay = status == R.string.wake_service_preparing ? 600 : running ? 3500 : 1800;
            main.postDelayed(refreshWake, delay);
        }
    }

    String wakeLabel(int status, String name) {
        if (status == R.string.wake_panel_ready) return getString(R.string.wake_panel_ready, name);
        if (status == R.string.wake_notification_ready) return getString(R.string.wake_notification_ready, name);
        return getString(status);
    }

    private boolean canStartWake() {
        return WakeService.hasAccess(this) && WakeService.packsAvailable(this);
    }

    private void startWakeIfReady() {
        if (WakeService.enabled() || !wakeRequested() || !canStartWake()) return;
        try {
            startForegroundService(new Intent(this, WakeService.class));
            main.removeCallbacks(refreshWake);
            main.postDelayed(refreshWake, 400);
        } catch (RuntimeException error) {
            setWakeRequested(false);
            WakeService.setScreenOffEnabled(this, false);
            updateWakeOptions();
            notice(R.string.wake_failed);
        }
    }

    void changeBackgroundWake(boolean enabled) {
        enableScreenOffPending = false;
        awaitingWakePacks = false;
        awaitingNotificationSettings = false;
        if (enabled) {
            handsFree.setChecked(wakeRequested());
            configureWake();
            return;
        }
        setWakeRequested(false);
        WakeService.setScreenOffEnabled(this, false);
        stopService(new Intent(this, WakeService.class));
        WakeBootReceiver.clear(this);
        TikTokService.dismissWakePanel();
        updateWakeOptions();
        notice(R.string.wake_stopped);
    }

    private void configureWake() {
        if (!WakeService.packsAvailable(this)) {
            awaitingWakePacks = true;
            VoiceImportActivity.open(this, false);
            return;
        }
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
            awaitingNotificationSettings = true;
            try {
                startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
            } catch (android.content.ActivityNotFoundException | SecurityException unavailable) {
                awaitingNotificationSettings = false;
                enableScreenOffPending = false;
                notice(R.string.wake_notification_required);
            }
            return;
        }
        finishScreenOffSetup();
        if (accepting) startWakeIfReady();
    }

    private void explainAccess() {
        new android.app.AlertDialog.Builder(this)
                .setTitle(R.string.accessibility_service)
                .setMessage(R.string.access_disclosure)
                .setNegativeButton(R.string.access_decline, null)
                .setPositiveButton(R.string.access_continue, (d, w) ->
                        startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))).show();
    }

    private void finishScreenOffSetup() {
        if (canStartWake()) {
            setWakeRequested(true);
            if (enableScreenOffPending) WakeService.setScreenOffEnabled(this, true);
        }
        enableScreenOffPending = false;
        updateWakeOptions();
    }

    private LinearLayout section(int title) {
        LinearLayout block = new LinearLayout(this);
        block.setOrientation(LinearLayout.VERTICAL);
        block.setPadding(dp(16), dp(16), dp(16), dp(16));
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(-1, -2);
        size.topMargin = dp(12);
        settings.addView(block, size);
        TextView heading = label(getString(title));
        heading.setTextSize(19);
        heading.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        heading.setAccessibilityHeading(true);
        block.addView(heading);
        return block;
    }

    private TextView label(String text) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(15);
        return label;
    }

    private Button action(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setFilterTouchesWhenObscured(true);
        button.setAllCaps(false);
        button.setTextSize(16);
        button.setMinHeight(dp(52));
        button.setPaddingRelative(dp(16), dp(10), dp(16), dp(10));
        button.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        button.setGravity(Gravity.CENTER);
        return button;
    }

    // Keep the original controls, tags and permission listeners, including PrivateGate's lock.
    private void prepareRows(LinearLayout parent) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View row = parent.getChildAt(i);
            if (row instanceof LinearLayout block) {
                prepareRows(block);
            } else if (row instanceof TextView text) {
                var size = (LinearLayout.LayoutParams) row.getLayoutParams();
                size.width = LinearLayout.LayoutParams.MATCH_PARENT;
                size.height = LinearLayout.LayoutParams.WRAP_CONTENT;
                size.topMargin = i == 0 ? 0 : dp(8);
                text.setSingleLine(false);
                text.setEllipsize(null);
                text.setLineSpacing(0f, 1.12f);
                if (text instanceof Button button) {
                    button.setMinHeight(dp(52));
                    button.setTextSize(16);
                    button.setAllCaps(false);
                    button.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                    if (button instanceof CheckBox) {
                        button.setPaddingRelative(dp(8), dp(8), dp(4), dp(8));
                    } else {
                        button.setPaddingRelative(dp(14), dp(12), dp(14), dp(12));
                    }
                }
            }
        }
    }

    // Compose owns the palette, including manual theme and accent overrides.
    void themeSettings(int surface, int ink, int secondary, int accent, int fill) {
        tintRows(settingsCard, surface, ink, secondary, accent, fill);
    }

    private void tintRows(LinearLayout parent, int surface, int ink, int secondary, int accent, int fill) {
        for (int i = 0; i < parent.getChildCount(); i++) {
            View row = parent.getChildAt(i);
            if (row instanceof LinearLayout block) {
                if (block != settings) block.setBackground(rounded(surface));
                tintRows(block, surface, ink, secondary, accent, fill);
            } else if (row instanceof CheckBox check) {
                check.setTextColor(ink);
                check.setButtonTintList(ColorStateList.valueOf(accent));
            } else if (row instanceof Button button) {
                button.setBackgroundTintList(null);
                button.setBackground(new android.graphics.drawable.RippleDrawable(
                        ColorStateList.valueOf((accent & 0x00ffffff) | 0x30000000), rounded(fill), null));
                button.setTextColor(ink);
            } else if (row instanceof TextView text) {
                text.setTextColor(text == wakeStatus ? accent : text.isAccessibilityHeading() ? ink : secondary);
            }
        }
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
            updateWakeOptions();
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

    private boolean canTapMic() {
        return accepting && hasWindowFocus() && !isFinishing() && !isDestroyed()
                && !systemVoicePending && prompt == null;
    }

    void tapMic(String displayedMode, int displayedPage) {
        if (!canTapMic()) return;
        HomeState current = model.getState().getValue();
        switch (HomeVoiceAction.resolve(displayedMode, displayedPage, current.getMode(), current.getPage())) {
            case STOP -> stopTurn();
            case START -> startListeningWithPermission();
            case INTERRUPT -> {
                // Preserve read-only topics, but drop pending confirmations and one-shot actions.
                conversation.startTurn();
                VoiceInput handoff = new VoiceInput(this, true);
                voice = handoff;
                handoff.afterSpeech(speaker, () -> {
                    HomeState state = model.getState().getValue();
                    if (voice != handoff || !"preparing".equals(state.getMode())) return;
                    voice = null;
                    model.interrupt();
                    if (displayedPage == state.getPage() && canTapMic() && WakeService.canHearCommand(this)) {
                        startListeningWithPermission();
                    }
                });
                notice(R.string.voice_preparing);
            }
            case IGNORE -> { }
        }
    }

    void startListeningWithPermission() {
        if (systemVoicePending || VoiceImportActivity.prompt(this, VoicePack.selected(this).tag)) return;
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
        Intent request = VoiceInput.commandRequest(this)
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
        if (code == 4) {
            notice(result == RESULT_OK ? R.string.default_assistant_active : R.string.default_assistant_declined);
            return;
        }
        if (code != 3) return;
        finishSystemVoice();
        if (result != RESULT_OK || data == null) return;
        String phrase = VoiceInput.systemResult(data);
        if (phrase == null) {
            notice(R.string.no_command);
            return;
        }
        // Results arrive before onResume. Deliver once while the activity is active.
        main.post(() -> {
            if (accepting && !isDestroyed() && !isFinishing() && !systemVoicePending && prompt == null)
                onVoiceCommand(phrase);
        });
    }

    private void onVoiceCommand(String phrase) {
        if (!accepting || isFinishing() || isDestroyed() || !WakeService.canHearCommand(this)) return;
        if (reviewVoice.isChecked() && !CommandParser.isCancel(CommandParser.command(phrase))) {
            input(null, phrase, true);
        } else {
            runCommand(conversation.waiting() ? phrase : SpeechCorrections.resolve(this, phrase));
        }
    }

    private void startListening() {
        if (systemVoicePending) return;
        conversation.startTurn();
        speaker.stop();
        spoken = true;
        cancelAnswer();
        TikTokService.dismissWakePanel();
        if (voice != null) voice.close();
        voice = new VoiceInput(this, true);
        HomeUi.meter(0f);
        notice(R.string.voice_preparing);
        voice.listenCommand(() -> {
            notice(R.string.listening);
            SpeechPace.listening(getWindow().getDecorView());
        }, text -> {
            if (!accepting) return;
            if (getString(R.string.voice_processing).equals(text)) model.notice(text, "recognizing");
            else if (text.isBlank() || SensitiveData.privateQuery(text)) notice(R.string.listening);
            else model.notice(getString(R.string.voice_draft, text), "listening");
        }, this::onVoiceCommand, this::notice, suggestion -> {
            // The two decoders may disagree. Always let the user
            // correct or dismiss its suggestion, even when ordinary review is off.
            if (accepting && !isFinishing() && !isDestroyed() && WakeService.canHearCommand(this)) {
                input(null, suggestion, true);
            }
        });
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
        input(followUp, initial, false);
    }

    private void input(String followUp, String initial, boolean review) {
        if (!accepting || isFinishing() || isDestroyed() || systemVoicePending || prompt != null) return;
        if (followUp == null) {
            conversation.startTurn();
            spoken = review;
        }
        speaker.stop();
        boolean confirming = conversation.confirming();
        boolean canRevise = confirming && conversation.editingReminder();
        boolean[] editingByHand = {false};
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
        editor.setHint(canRevise ? R.string.revise_reminder_hint :
                followUp == null ? R.string.input_hint : R.string.reply_hint);
        editor.setText(initial);
        editor.setSelection(initial.length());
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(review ? getString(R.string.review_heard) :
                        followUp == null ? getString(R.string.type_command) : AssistantProfile.name(this))
                .setMessage(followUp)
                .setView(confirming && !canRevise ? null : review ? SpeechCorrections.review(this, editor, initial) : editor)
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
            if (review && !confirming) SpeechCorrections.rememberReview(this, editor, initial, phrase);
            positive.setEnabled(false);
            main.removeCallbacks(expirePrompt);
            prompt = null;
            dialog.dismiss();
            speaker.stop();
            VoiceInput.closeActive();
            runCommand(phrase);
        };
        positive.setOnClickListener(v -> {
            String reply = editor.getText().toString().trim();
            send.accept(confirming && (!canRevise || reply.isEmpty()) ? "confirm" : reply);
        });
        if (canRevise) {
            // Claim the microphone turn as soon as the user starts editing a reminder.
            // An empty IME action must never accept the draft.
            editor.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                    if (prompt != dialog || !dialog.isShowing()) return;
                    positive.setText(s.toString().isBlank() ? R.string.action_yes : R.string.revise_reminder_check);
                    if (s.length() == 0 || editingByHand[0]) return;
                    editingByHand[0] = true;
                    speaker.stop();
                    VoiceInput.closeActive();
                    dialog.setTitle(AssistantProfile.name(MainActivity.this));
                }
                @Override public void afterTextChanged(android.text.Editable s) {}
            });
            editor.setOnEditorActionListener((v, action, key) -> {
                if (action != EditorInfo.IME_ACTION_DONE) return false;
                if (!editor.getText().toString().isBlank()) positive.performClick();
                return true;
            });
        }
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
                if (dialog != prompt || !dialog.isShowing() || !VoicePack.selected(this).available(this)
                        || editingByHand[0]) return;
                if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return;
                voice = new VoiceInput(this, false);
                // Keep follow-up answers on the same offline path as the in-app microphone.
                voice.listen(() -> {
                    dialog.setTitle(R.string.listening);
                    SpeechPace.listening(dialog.getWindow().getDecorView());
                }, response -> {
                    if (!editingByHand[0]) send.accept(response);
                }, error -> {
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
        main.removeCallbacks(refreshWake);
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

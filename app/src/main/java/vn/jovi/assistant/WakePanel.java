package vn.jovi.assistant;

import android.Manifest;
import android.app.LocaleManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;

import static vn.jovi.assistant.WakeIsland.Icon;
import static vn.jovi.assistant.WakeIsland.Wave;
import static vn.jovi.assistant.WakeIsland.INK;
import static vn.jovi.assistant.WakeIsland.SUBTLE;
import static vn.jovi.assistant.WakeIsland.CYAN;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Consumer;
import java.util.function.IntSupplier;
import java.util.concurrent.Future;

final class WakePanel {
    interface CommandHandler {
        void run(Context display, int windowId, String phrase, Consumer<String> feedback, Consumer<String> askQuestion);
    }

    private final Context context;
    private final WindowManager windows;
    private final CommandHandler commands;
    private final IntSupplier activeWindow;
    private final Runnable cancelPendingCommand;
    private final CommandSession session = new CommandSession();
    private TextToSpeech speech;
    private boolean speechReady;
    private int promptGeneration;
    private boolean speechPausesWake;
    private VoiceInput voice;
    private Future<?> question;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable dismiss = this::close;
    private LinearLayout panel;
    private final PanelFollowUp turns = new PanelFollowUp();
    private final Runnable stopQuestions = () -> endQuestions(R.string.panel_local_ended);
    private TextView phase;
    private Wave wave, miniWave;
    private IslandActions quickBar;
    private TextView miniStatus;
    private TextView localTopics;
    private Button localAction;
    private Button promptReply;
    private int origin;
    private int cycle;
    private boolean localTopic;
    private boolean compact;
    private Button followUp;
    private Button stopSpeech;
    private VoiceInput stopOnly;
    private Button interruptSpeech;
    private PanelInterrupt.Window interruptWindow;
    private final Runnable interruptTimeout = this::finishInterrupt;
    private Runnable speechDeadline;
    private boolean screenReceiverRegistered;
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) close();
        }
    };

    WakePanel(Context context, CommandHandler commands, IntSupplier activeWindow, Runnable cancelPendingCommand) {
        this.context = context;
        this.commands = commands;
        this.activeWindow = activeWindow;
        this.cancelPendingCommand = cancelPendingCommand;
        windows = context.getSystemService(WindowManager.class);
        try {
            speech = new TextToSpeech(context, result -> handler.post(() -> {
                speechReady = speech != null && result == TextToSpeech.SUCCESS;
            }));
        } catch (RuntimeException unavailable) {
            speechReady = false;
        }
    }

    boolean canShow() {
        return WakeService.canHearCommand(context) && TikTokService.canShowAssistant();
    }

    boolean show() {
        if (!canShow() || context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) return false;
        close();

        Context display = localizedContext();
        float density = display.getResources().getDisplayMetrics().density;
        int ink = INK, muted = SUBTLE, teal = CYAN, tint = 0x2538c8c3, onTeal = 0xff04252b;
        var card = new WakeIsland(display) {
            @Override protected void onConfigurationChanged(Configuration config) {
                super.onConfigurationChanged(config);
                if (panel == this) close();
            }
            @Override protected void onDetachedFromWindow() {
                super.onDetachedFromWindow();
                if (panel == this) {
                    panel = null;
                    cancelPendingCommand.run();
                    close();
                }
            }
        };
        card.setOrientation(LinearLayout.VERTICAL);
        card.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        if (android.os.Build.VERSION.SDK_INT >= 30) card.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS);
        card.size(false);
        String name = AssistantProfile.name(context);
        card.setAccessibilityPaneTitle(name);
        var crown = new FrameLayout(display);
        card.addView(crown, -1, -2);
        Wave spectrum = new Wave(display, card.motion(), true);
        var shine = new FrameLayout.LayoutParams(dp(108),dp(32),Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        crown.addView(spectrum,shine);
        var header = new LinearLayout(display);
        header.setGravity(Gravity.CENTER_VERTICAL);
        var headerBox = new FrameLayout.LayoutParams(-1, -2);
        crown.addView(header, headerBox);
        var home = icon(display, Icon.OPEN, R.string.overlay_open);
        home.setOnClickListener(view -> {
            if (panel != card) return;
            boolean allowed = canShow();
            close();
            if (allowed) {
                try {
                    context.startActivity(new Intent(context, MainActivity.class)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                } catch (SecurityException | android.content.ActivityNotFoundException ignored) {
                    android.widget.Toast.makeText(display, R.string.overlay_open_error,
                            android.widget.Toast.LENGTH_SHORT).show();
                }
            }
        });
        header.addView(home, dp(48), dp(48));
        var toggle = icon(display, Icon.MINUS, R.string.overlay_collapse);
        header.addView(toggle, dp(48), dp(48));
        var exit = icon(display, Icon.CLOSE, R.string.wake_close);
        exit.setOnClickListener(view -> { if (panel == card) close(); });
        header.addView(exit, dp(48), dp(48));
        var activity = label(display, 15, teal);
        activity.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        activity.setGravity(Gravity.CENTER);
        activity.setPadding(dp(6), dp(1), dp(6), dp(8));
        activity.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        activity.setVisibility(View.GONE);
        card.addView(activity, -1, -2);
        var body = new LinearLayout(display);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(4), 0, dp(4), 0);
        var transcript = label(display, 16, ink);
        transcript.setBackground(WakeIsland.surface(0x36c6e9ff,22,density));
        transcript.setGravity(Gravity.CENTER_VERTICAL);
        transcript.setMinHeight(dp(43));
        transcript.setCompoundDrawablesRelativeWithIntrinsicBounds(new WakeIsland.Glyph(display,Icon.MIC,19,CYAN),null,null,null);
        transcript.setCompoundDrawablePadding(dp(8));
        transcript.setPadding(dp(12), dp(7), dp(12), dp(7));
        transcript.setMaxLines(4);
        transcript.setEllipsize(TextUtils.TruncateAt.END);
        transcript.setHint(R.string.island_hint);
        transcript.setHintTextColor(0xffc3d9e6);
        transcript.setVisibility(View.GONE);
        body.addView(transcript, -1, -2);
        var status = label(display, 16, ink);
        status.setPadding(dp(8), dp(7), dp(8), dp(6));
        status.setLineSpacing(dp(2),1);
        status.setVisibility(View.GONE);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        body.addView(status, -1, -2);
        var answerScroll = new android.widget.ScrollView(display) {
            @Override protected void onMeasure(int width, int height) {
                int limit = MeasureSpec.getMode(height) == MeasureSpec.UNSPECIFIED
                        ? dp(252) : Math.min(MeasureSpec.getSize(height), dp(252));
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        answerScroll.addView(body);
        card.addView(answerScroll, -1, -2);
        var stop = button(display, R.string.overlay_stop, teal, tint);
        var actions = new LinearLayout(display);
        body.addView(actions, -1, -2);
        actions.addView(stop, new LinearLayout.LayoutParams(0,-2,1));
        stop.setOnClickListener(view -> {
            if (panel == card && speechDeadline != null) speechDeadline.run();
        });
        var interrupt = button(display, R.string.voice_interrupt_new, onTeal, teal);
        interrupt.setVisibility(View.GONE);
        var nextParams = new LinearLayout.LayoutParams(0,-2,1.45f);
        nextParams.setMarginStart(dp(4));
        actions.addView(interrupt, nextParams);
        interrupt.setOnClickListener(view -> {
            if (panel != card || speechDeadline == null || compact || !interrupt.isShown()) return;
            if (!safeWindow() || ReaderActivity.isReading() || VoiceInput.inUse() && stopOnly == null) {
                close();
                return;
            }
            // Invalidate queued TTS events and discard the pending confirmation before opening a new turn.
            promptGeneration++;
            clearSpeechDeadline();
            stopPlayback();
            if (session.waiting()) session.clear();
            else session.startTurn();
            cancelPendingCommand.run();
            int turn = ++cycle;
            answerScroll.scrollTo(0, 0);
            indicate(R.string.voice_preparing);
            resetDismiss(15_000);
            handler.postDelayed(() -> {
                if (panel != card || cycle != turn) return;
                if (!safeWindow() || compact || VoiceInput.inUse() || ReaderActivity.isReading()) {
                    close();
                    return;
                }
                try {
                    startCommand(display, card, transcript, status, false);
                } finally {
                    if (speechDeadline == null) releaseSpeechPause();
                }
            }, 280);
        });
        var reply = button(display, R.string.panel_prompt_reply, onTeal, teal);
        body.addView(reply, -1, -2);
        var topics = label(display, 14, muted);
        topics.setText(R.string.panel_local_topics);
        topics.setPadding(dp(4), 0, dp(4), dp(6));
        topics.setTextSize(13);
        topics.setVisibility(View.GONE);
        body.addView(topics, -1, -2);
        var questions = button(display, R.string.panel_local_offer, teal, tint);
        var replies = new LinearLayout(display);
        body.addView(replies,-1,-2);
        replies.addView(questions,new LinearLayout.LayoutParams(0,-2,1.6f));
        questions.setOnClickListener(view -> {
            if (panel != card || !questions.isShown()) return;
            if (turns.active()) {
                endQuestions(R.string.panel_local_ended);
                return;
            }
            // This tap opts into only the current panel and never changes the preference.
            turns.requestByTap();
            beginQuestion(display, card, transcript, status);
        });
        var again = button(display, R.string.overlay_again, onTeal, teal);
        var buttonParams = new LinearLayout.LayoutParams(0,-2,1);
        buttonParams.setMarginStart(dp(4));
        replies.addView(again, buttonParams);
        again.setOnClickListener(view -> {
            if (panel != card || !again.isShown()) return;
            if (!canShow() || ReaderActivity.isReading() || display.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                close();
                return;
            }
            answerScroll.scrollTo(0, 0);
            startCommand(display, card, transcript, status, false);
        });

        var quick = new IslandActions(display, () -> { if (panel==card) openAlarm(); }, query -> {
            if (panel != card || !canTapSuggestion()) return;
            if (!abandonInput()) return;
            showTranscript(transcript,query);
            answerScroll.scrollTo(0,0);
            localTopic = session.resolvePanelTopic(query, SystemClock.elapsedRealtime()) != null;
            int turn = cycle;
            Consumer<String> result = value -> {
                if (turn == cycle && panel == card) respond(display,card,transcript,status,value);
            };
            if (WebSummary.weather(query)) askGemini(display,card,transcript,status,query);
            else if (!session.receiveIslandTopic(display,query,result)) close();
        });
        var quickParams = new LinearLayout.LayoutParams(-1,-2);
        quickParams.topMargin = dp(8);
        body.addView(quick,quickParams);
        int screen = context.getResources().getConfiguration().screenWidthDp;
        int expanded = dp(Math.min(390, Math.max(1, screen - 24)));
        var params = new WindowManager.LayoutParams(expanded, -2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.y = dp(3);
        params.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_NEVER;
        if (Build.VERSION.SDK_INT >= 30) params.setFitInsetsTypes(WindowInsets.Type.systemBars()
                | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
        params.setTitle("Jovi wake panel");
        var handle = new android.widget.FrameLayout(display) {
            @Override public boolean performClick() {
                return super.performClick();
            }
            final int slop = android.view.ViewConfiguration.get(display).getScaledTouchSlop();
            float startX, startY;
            int x, y;
            boolean moving;
            @Override public boolean onTouchEvent(android.view.MotionEvent event) {
                if (panel != card) return false;
                switch (event.getActionMasked()) {
                    case android.view.MotionEvent.ACTION_DOWN -> {
                        moving = false;
                        startX = event.getRawX();
                        startY = event.getRawY();
                        x = params.x;
                        y = params.y;
                    }
                    case android.view.MotionEvent.ACTION_MOVE -> {
                        float dx = event.getRawX() - startX;
                        float dy = event.getRawY() - startY;
                        if (Math.hypot(dx, dy) > slop) moving = true;
                        if (moving) place(card, params, x + Math.round(dx), y + Math.round(dy));
                    }
                    case android.view.MotionEvent.ACTION_UP -> {
                        if (!moving && Math.hypot(event.getRawX() - startX, event.getRawY() - startY) <= slop) {
                            performClick();
                        }
                    }
                    case android.view.MotionEvent.ACTION_POINTER_DOWN, android.view.MotionEvent.ACTION_CANCEL -> moving = true;
                }
                return true;
            }
        };
        var identity = new LinearLayout(display);
        identity.setGravity(Gravity.CENTER_VERTICAL);
        identity.setPadding(dp(6),0,0,0);
        identity.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        handle.addView(identity,-1,-1);
        var moon = new ImageView(display);
        moon.setImageDrawable(new WakeIsland.Glyph(display,Icon.MOON,28,INK));
        identity.addView(moon,dp(29),dp(29));
        var title = label(display, 18, ink);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(6),0,dp(7),0);
        title.setText(name);
        title.setMaxWidth(Math.max(dp(52),expanded-dp(266)));
        identity.addView(title,-2,-2);
        var badge = label(display,10,INK);
        badge.setText(R.string.island_ai);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(WakeIsland.surface(0x453acbbe,12,density));
        badge.setPadding(dp(6),dp(2),dp(6),dp(2));
        badge.setCompoundDrawablesRelativeWithIntrinsicBounds(shape(0xff83ffe7,5,6),null,null,null);
        badge.setCompoundDrawablePadding(dp(4));
        if (screen>=312 && display.getResources().getConfiguration().fontScale<=1.3f) identity.addView(badge,-2,-2);
        var smallWave = new Wave(display,card.motion(),true);
        handle.addView(smallWave,new FrameLayout.LayoutParams(dp(56),dp(24),Gravity.CENTER_VERTICAL|Gravity.START));
        smallWave.setVisibility(View.GONE);
        var smallState = label(display,13,CYAN);
        smallState.setSingleLine();
        smallState.setEllipsize(TextUtils.TruncateAt.END);
        smallState.setGravity(Gravity.CENTER_VERTICAL);
        smallState.setPaddingRelative(dp(64),0,0,0);
        smallState.setVisibility(View.GONE);
        handle.addView(smallState,-1,-1);
        handle.setContentDescription(display.getString(R.string.overlay_move, name));
        handle.setFocusable(true);
        handle.setFilterTouchesWhenObscured(true);
        header.addView(handle, 0, new LinearLayout.LayoutParams(0, dp(48), 1));
        handle.setOnClickListener(view -> toggle.performClick());
        boolean centered = screen >= 388 && display.getResources().getConfiguration().fontScale <= 1.16f
                && title.getPaint().measureText(name) + dp(13) <= expanded / 2 - dp(132);
        if (centered) {
            title.setMaxWidth(expanded / 2 - dp(132));
            // Place the live wave between the name and the controls.
            headerBox.topMargin = dp(24);
            shine.topMargin = dp(32);
            shine.width = dp(90);
        } else {
            // On narrow screens reserve a separate row to avoid name/control overlap.
            headerBox.topMargin = dp(31);
            shine.topMargin = dp(1);
            shine.width = dp(98);
        }
        card.splitWave(!centered);
        spectrum.setLayoutParams(shine);
        header.setLayoutParams(headerBox);

        toggle.setOnClickListener(view -> {
            if (panel != card) return;
            compact = !compact;
            if (compact) {
                finishInterrupt();
                if (turns.active()) endQuestions(R.string.panel_local_ended);
                else turns.reset(false);
                if (session.waiting() && voice != null) {
                    close();
                    return;
                }
                if (panel != card) return;
            }
            quick.reset();
            answerScroll.setVisibility(compact ? View.GONE : View.VISIBLE);
            home.setVisibility(compact ? View.GONE : View.VISIBLE);
            identity.setVisibility(compact ? View.GONE : View.VISIBLE);
            activity.setVisibility(compact || activity.getText().length()==0 ? View.GONE : View.VISIBLE);
            smallState.setVisibility(compact ? View.VISIBLE : View.GONE);
            spectrum.setVisibility(compact ? View.GONE : View.VISIBLE);
            smallWave.setVisibility(compact ? View.VISIBLE : View.GONE);
            headerBox.topMargin = compact ? 0 : dp(centered ? 24 : 31);
            header.setLayoutParams(headerBox);
            card.size(compact);
            if (!compact && voice == null && question == null && speechDeadline == null
                    && !session.waiting() && !ReaderActivity.isReading() && safeWindow())
                quickBar.setVisibility(View.VISIBLE);
            toggle.setImageDrawable(new WakeIsland.Glyph(display,compact ? Icon.PLUS : Icon.MINUS,19,INK));
            toggle.setContentDescription(display.getString(compact ? R.string.overlay_expand : R.string.overlay_collapse));
            params.width = compact ? Math.min(dp(256), expanded) : expanded;
            place(card,params,params.x,params.y);
            card.post(() -> { if (panel == card) card.emerge(false); });
        });
        card.addOnLayoutChangeListener((view, left, top, right, bottom, l, t, r, b) -> {
            if (panel == card && (right - left != r - l || bottom - top != b - t))
                place(card, params, params.x, params.y);
        });
        try {
            windows.addView(card, params);
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException failure) {
            android.util.Log.w("Jovi", "Could not show wake panel", failure);
            return false;
        }

        panel = card;
        phase = activity;
        wave = spectrum;
        miniWave = smallWave;
        miniStatus = smallState;
        quickBar = quick;
        card.post(() -> { if (panel == card) card.emerge(true); });
        localAction = questions;
        localTopics = topics;
        promptReply = reply;
        compact = false;
        followUp = again;
        stopSpeech = stop;
        interruptSpeech = interrupt;
        session.onInvalidated(this::close);
        var filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(screenOff, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(screenOff, filter);
        }
        screenReceiverRegistered = true;
        startCommand(display, card, transcript, status, WakeService.openingQuestion());
        return panel == card;
    }

    private void startCommand(Context display, View card, TextView transcript, TextView status, boolean combined) {
        // A new explicit command discards the old page and every pending action.
        cycle++;
        if (voice != null) voice.close();
        voice = null;
        session.startTurn();
        cancelPendingCommand.run();
        turns.reset(PanelFollowUp.enabled(display));
        localTopic = false;
        localAction.setVisibility(View.GONE);
        localTopics.setVisibility(View.GONE);
        promptReply.setVisibility(View.GONE);
        followUp.setVisibility(View.GONE);
        quickBar.reset();
        quickBar.setVisibility(View.GONE);
        transcript.setContentDescription(null);
        transcript.setText("");
        transcript.setVisibility(View.GONE);
        status.setText("");
        status.setVisibility(View.GONE);
        resetDismiss(35_000);
        origin = activeWindow.getAsInt();
        listen(display, card, transcript, status, combined);
    }

    private boolean safeWindow() {
        return origin >= 0 && canShow() && TikTokService.samePanelWindow(origin)
                && context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    private boolean canTapSuggestion() {
        return panel != null && !compact && quickBar.isShown() && safeWindow() && !session.waiting()
                && !turns.active() && !ReaderActivity.isReading() && question == null && speechDeadline == null;
    }

    private boolean abandonInput() {
        cycle++;
        VoiceInput old = voice;
        voice = null;
        if (old != null) old.close();
        session.clear();
        cancelPendingCommand.run();
        // Clearing a pending command also forgets the service's page. Rebind only
        // to the very same foreground window, otherwise dismiss the panel.
        if (origin != activeWindow.getAsInt() || !safeWindow()) {
            close();
            return false;
        }
        localTopic = false;
        localTopics.setVisibility(View.GONE);
        localAction.setVisibility(View.GONE);
        followUp.setVisibility(View.GONE);
        quickBar.reset();
        quickBar.setVisibility(View.GONE);
        turns.reset(false);
        indicate(0);
        resetDismiss(15_000);
        return true;
    }

    private void openAlarm() {
        if (!canTapSuggestion()) return;
        Context display = panel.getContext();
        var request = new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        var target = request.resolveActivity(display.getPackageManager());
        if (target != null && !target.getPackageName().equals("android")) {
            if (!AppPolicy.canLaunch(display, target.getPackageName())) {
                android.widget.Toast.makeText(display, R.string.island_clock_access,
                        android.widget.Toast.LENGTH_LONG).show();
                return;
            }
            request.setComponent(target);
            close();
            try {
                // Without a time or EXTRA_SKIP_UI, Android asks the user to choose the alarm.
                display.startActivity(request);
                return;
            } catch (SecurityException | android.content.ActivityNotFoundException ignored) {}
        }
        android.widget.Toast.makeText(display,R.string.clock_unavailable,android.widget.Toast.LENGTH_SHORT).show();
    }

    private void bindMeter(VoiceInput source) {
        Wave full = wave, small = miniWave;
        source.setMeter(level -> {
            full.level(level);
            small.level(level);
        });
    }

    private void indicate(int message) {
        if (phase == null) return;
        Wave.Mode state = Wave.Mode.SPEAK;
        if (message==0 || message==R.string.panel_local_ended || message==R.string.panel_local_unhandled)
            state = Wave.Mode.IDLE;
        else if (message==R.string.voice_preparing) state = Wave.Mode.READY;
        else if (message==R.string.listening || message==R.string.panel_prompt_ready ||
                message==R.string.voice_change_listening) state = Wave.Mode.LISTEN;
        else if (message==R.string.voice_processing || message==R.string.island_work) state = Wave.Mode.WORK;
        wave.mode(state);
        miniWave.mode(state);
        if (message==0) phase.setText("");
        else phase.setText(message);
        phase.setVisibility(message==0 || compact ? View.GONE : View.VISIBLE);
        if (state==Wave.Mode.IDLE) miniStatus.setText(AssistantProfile.name(context));
        else miniStatus.setText(message);
        // Let the user pick a shortcut until the recognizer delivers a final command.
        if (message==R.string.island_work) quickBar.setVisibility(View.GONE);
    }

    private void resetDismiss(long delay) {
        handler.removeCallbacks(dismiss);
        handler.postDelayed(dismiss, delay);
    }

    private void listen(Context display, View card, TextView transcript, TextView status, boolean combined) {
        if (panel != card) return;
        boolean pending = session.waiting();
        boolean readingAtStart = ReaderActivity.isReading();
        if (!safeWindow() || (pending && (compact || readingAtStart))
                || (combined && (pending || readingAtStart || !WakeQuery.enabled(display)))) {
            close();
            return;
        }
        int current = cycle;
        // A confirmation keeps the original page. The optional Android provider is
        // only for a new, explicit command, never a reply or a buffered wake query.
        VoiceInput source = new VoiceInput(display, !pending && !readingAtStart);
        voice = source;
        bindMeter(source);
        indicate(combined ? R.string.voice_processing : R.string.voice_preparing);
        Runnable ready = () -> {
            if (voice != source || panel != card) return;
            if (combined || !safeWindow()) {
                close();
                return;
            }
            indicate(pending ? R.string.panel_prompt_ready : R.string.listening);
            if (!pending && !readingAtStart) {
                transcript.setVisibility(View.VISIBLE);
                quickBar.setVisibility(View.VISIBLE);
            }
            SpeechPace.listening(card);
        };
        Consumer<String> failure = error -> {
            if (panel != card || voice != source) return;
            voice = null;
            if (transcript.length()==0) transcript.setVisibility(View.GONE);
            localTopic = false;
            session.clear();
            respond(display, card, transcript, status, error);
        };
        Consumer<String> promptHandler = prompt -> {
            if (panel != card || current != cycle) return;
            if (!safeWindow()) {
                close();
                return;
            }
            localTopic = false;
            quickBar.setVisibility(View.GONE);
            status.setVisibility(View.VISIBLE);
            status.setText(prompt);
            resetDismiss(session.promptTimeout());
            Runnable replyNow = () -> {
                if (panel != card || current != cycle || !session.waiting()) return;
                promptReply.setVisibility(View.GONE);
                followUp.setVisibility(View.VISIBLE);
                listen(display, card, transcript, status, false);
            };
            speakThen(display, card, prompt, 30_000, null, completed -> {
                // A timeout, playback error or manual stop must never open a confirmation mic.
                if (PanelFollowUp.mayReopen(completed, compact, VoiceInput.inUse())) replyNow.run();
                else {
                    promptReply.setOnClickListener(v -> { if (v.isShown()) replyNow.run(); });
                    promptReply.setVisibility(View.VISIBLE);
                    followUp.setVisibility(View.VISIBLE);
                }
            });
        };
        Consumer<String> result = text -> {
            if (panel != card || voice != source) return;
            if (!safeWindow() || pending != session.waiting()) {
                close();
                return;
            }
            if (combined) {
                // A buffered question may originate before any panel was visible.
                // Keep corrections, online lookup and the general dispatcher out of this path.
                if (!WakeQuery.enabled(display) || ReaderActivity.isReading() || compact) {
                    close();
                    return;
                }
                if (WakeLaunch.target(text) != null) {
                    voice = null;
                    localTopic = false;
                    indicate(0);
                    showTranscript(transcript, text);
                    WakeLaunch.review(display, session, text, promptHandler, response -> {
                        if (current == cycle && panel == card && safeWindow())
                            respond(display, card, transcript, status, response);
                    });
                    return;
                }
                if (!WakeQuery.allowed(text) || !session.receiveWakeTopic(display, text, answer -> {
                    voice = null;
                    localTopic = true;
                    showTranscript(transcript, text);
                    respond(display, card, transcript, status, answer);
                })) failure.accept(display.getString(R.string.no_command));
                return;
            }
            voice = null;
            followUp.setVisibility(View.GONE);
            indicate(0);
            String stripped = pending ? text : WakeAlias.strip(display, text);
            String reply = CommandParser.command(stripped);
            if (restrictToReadingStop(readingAtStart, ReaderActivity.isReading())) {
                if (ReaderActivity.isStopCommand(reply) || CommandParser.isCancel(reply)) {
                    ReaderActivity.run(display, "stop reading",
                            response -> respond(display, card, transcript, status, response));
                } else close();
                return;
            }
            if (PanelFollowUp.dismisses(stripped)) {
                close();
                return;
            }
            quickBar.setVisibility(View.GONE);
            quickBar.reset();
            indicate(R.string.island_work);
            String command = pending ? text : SpeechCorrections.resolve(display, text);
            if (text.equals(command)) showTranscript(transcript, text);
            else showTranscript(transcript, display.getString(R.string.panel_corrected, text, command));
            localTopic = !pending && session.resolvePanelTopic(
                    WakeAlias.strip(display, command), SystemClock.elapsedRealtime()) != null;
            resetDismiss(15_000);
            Consumer<String> feedback = response -> {
                if (current == cycle) respond(display, card, transcript, status, response);
            };
            Consumer<String> question = prompt -> {
                if (current == cycle) askGemini(display, card, transcript, status, prompt);
            };
            session.receive(display, command, promptHandler, feedback, question, confirmed -> {
                if (current == cycle && panel == card)
                    commands.run(display, origin, confirmed, feedback, question);
            });
        };
        Consumer<String> preview = text -> {
            if (voice != source || panel != card) return;
            if (display.getString(R.string.voice_processing).equals(text)) indicate(R.string.voice_processing);
            else if (!combined) showTranscript(transcript, text);
        };
        if (pending || readingAtStart) source.listen(ready, result, failure);
        else if (!combined && useSystemSpeech(WakeAlias.systemSpeechEnabled(display), pending, readingAtStart))
            source.listenInPanel(ready, preview, result, failure);
        else source.listenCommand(ready, preview, result, failure);
    }

    private void beginQuestion(Context display, View card, TextView transcript, TextView status) {
        if (panel != card) return;
        long now = SystemClock.elapsedRealtime();
        if (!safeWindow() || compact || !localTopic || session.waiting() || !session.hasPanelTopic(now)
                || !turns.permitted(PanelFollowUp.enabled(display))
                || ReaderActivity.isReading() || VoiceInput.inUse() || speechDeadline != null
                || !turns.begin(now)) {
            close();
            return;
        }
        cycle++;
        session.startTurn();
        handler.removeCallbacks(dismiss);
        handler.postDelayed(stopQuestions, PanelFollowUp.LIMIT_MS);
        quickBar.setVisibility(View.GONE);
        followUp.setVisibility(View.GONE);
        localTopics.setVisibility(View.GONE);
        localAction.setText(R.string.panel_local_end);
        localAction.setVisibility(View.VISIBLE);
        indicate(R.string.voice_preparing);
        VoiceInput source = new VoiceInput(display, true);
        voice = source;
        bindMeter(source);
        // Use the on-device command path even if Android speech is enabled. Never
        // display partial ambient speech, apply corrections or execute an action.
        source.listenCommand(() -> {
            if (voice != source || panel != card) return;
            if (!safeWindow() || compact || ReaderActivity.isReading()
                    || !turns.permitted(PanelFollowUp.enabled(display))) {
                close();
                return;
            }
            indicate(R.string.listening);
            phase.setText(display.getString(R.string.panel_local_listening, turns.currentTurn(), PanelFollowUp.MAX_TURNS));
            phase.setVisibility(View.VISIBLE);
            SpeechPace.listening(card);
        }, preview -> {
            if (voice == source && panel == card && display.getString(R.string.voice_processing).equals(preview))
                indicate(R.string.voice_processing);
        }, text -> {
            if (panel != card || voice != source) return;
            voice = null;
            handler.removeCallbacks(stopQuestions);
            if (!safeWindow() || compact || ReaderActivity.isReading()
                    || !turns.permitted(PanelFollowUp.enabled(display)) || !turns.finish(SystemClock.elapsedRealtime())) {
                close();
                return;
            }
            String stripped = WakeAlias.strip(display, text);
            if (PanelFollowUp.endsConversation(stripped)) {
                close();
                return;
            }
            // This is a dedicated read-only handler, with no fall-through to receive().
            if (!session.receivePanelTopic(display, stripped, response -> {
                showTranscript(transcript, text);
                respond(display, card, transcript, status, response);
            })) endQuestions(R.string.panel_local_unhandled);
        }, error -> {
            if (voice != source || panel != card) return;
            // Silence is an ordinary end of conversation, never a spoken retry loop.
            endQuestions(display.getString(R.string.no_command).equals(error) ? R.string.panel_local_ended : 0);
            if (panel == card && phase.getVisibility() == View.GONE) {
                phase.setText(error);
                phase.setVisibility(View.VISIBLE);
            }
        });
    }

    private void endQuestions(int message) {
        if (panel == null) return;
        handler.removeCallbacks(stopQuestions);
        turns.reset(false);
        if (voice != null) voice.close();
        voice = null;
        session.clear();
        localTopic = false;
        localAction.setVisibility(View.GONE);
        localTopics.setVisibility(View.GONE);
        followUp.setVisibility(View.VISIBLE);
        indicate(message);
        resetDismiss(15_000);
    }

    static boolean useSystemSpeech(boolean enabled, boolean waiting, boolean reading) {
        return enabled && !waiting && !reading;
    }

    static boolean restrictToReadingStop(boolean readingAtStart, boolean readingNow) {
        return readingAtStart || readingNow;
    }

    void close() {
        cycle++;
        handler.removeCallbacks(stopQuestions);
        turns.reset(false);
        localTopic = false;
        phase = null;
        wave = miniWave = null;
        quickBar = null;
        miniStatus = null;
        localAction = null;
        localTopics = null;
        promptReply = null;
        if (question != null) {
            question.cancel(true);
            question = null;
        }
        session.clear();
        promptGeneration++;
        clearSpeechDeadline();
        followUp = null;
        stopSpeech = null;
        interruptSpeech = null;
        handler.removeCallbacks(dismiss);
        stopPlayback();
        releaseSpeechPause();
        if (screenReceiverRegistered) {
            context.unregisterReceiver(screenOff);
            screenReceiverRegistered = false;
        }
        if (voice != null) {
            voice.close();
            voice = null;
        }
        if (panel != null) {
            cancelPendingCommand.run();
            var attached = panel;
            panel = null;
            try { windows.removeView(attached); }
            catch (IllegalArgumentException ignored) { /* Already detached. */ }
        }
    }

    private void askGemini(Context display, View card, TextView transcript, TextView status, String prompt) {
        if (panel != card || !canShow()) return;
        boolean online = GeminiQuestion.usesNetwork(prompt);
        if (online && !QuestionSettings.onlineEnabled(display)) {
            respond(display, card, transcript, status, display.getString(R.string.online_disabled));
            return;
        }
        if (question != null) question.cancel(true);
        quickBar.setVisibility(View.GONE);
        indicate(R.string.island_work);
        int current = cycle;
        status.setVisibility(View.VISIBLE);
        status.setText(online ? R.string.ai_waiting : R.string.local_thinking);
        handler.removeCallbacks(dismiss);
        handler.postDelayed(dismiss, 40000);
        question = GeminiQuestion.ask(display, handler, prompt, response -> {
            if (panel != card || current != cycle) return;
            question = null;
            if (!canShow() || (online && !QuestionSettings.onlineEnabled(display))) {
                close();
                return;
            }
            respond(display, card, transcript, status, response.text());
        });
    }

    void destroy() {
        close();
        try { if (speech != null) speech.shutdown(); }
        catch (RuntimeException removed) { /* Engine was uninstalled. */ }
        speech = null;
        speechReady = false;
    }

    private void respond(Context display, View card, TextView transcript, TextView status, String response) {
        if (panel != card) return;
        if (!canShow()) {
            close();
            return;
        }
        indicate(0);
        quickBar.reset();
        quickBar.setVisibility(View.GONE);
        followUp.setVisibility(View.GONE);
        localAction.setVisibility(View.GONE);
        localTopics.setVisibility(View.GONE);
        status.setVisibility(View.VISIBLE);
        status.setText(response);
        handler.removeCallbacks(dismiss);
        long readingTime = Math.min(120_000L, Math.max(15_000L, response.length() * 95L));
        Consumer<ShortDialogue.Topic> change = null;
        if (canChangeLocalAnswer(display)) {
            change = topic -> {
                cycle++;
                // Only a canonical local question crosses this boundary. A correction
                // never goes through receive(), learned rewrites or an app dispatcher.
                if (!session.receivePanelTopic(display, topic.query, answer -> {
                    showTranscript(transcript, display.getString(R.string.voice_change_result, display.getString(switch (topic) {
                        case BATTERY -> R.string.voice_change_battery;
                        case VOLUME -> R.string.voice_change_volume;
                        case DATE -> R.string.voice_change_date;
                        case TIME -> R.string.voice_change_time;
                    })));
                    respond(display, card, transcript, status, answer);
                })) endQuestions(R.string.panel_local_unhandled);
            };
        }
        speakThen(display, card, GeminiQuestion.spokenAnswer(response), readingTime, change, completed -> {
            if (!session.waiting() && !ReaderActivity.isReading()) {
                if (localTopic && safeWindow() && session.hasPanelTopic(SystemClock.elapsedRealtime())) {
                    if (turns.canBegin() && turns.permitted(PanelFollowUp.enabled(display))
                            && PanelFollowUp.mayReopen(completed, compact, VoiceInput.inUse())) {
                        beginQuestion(display, card, transcript, status);
                        return;
                    }
                    localTopics.setVisibility(View.VISIBLE);
                    localAction.setText(R.string.panel_local_offer);
                    localAction.setVisibility(View.VISIBLE);
                }
                followUp.setVisibility(View.VISIBLE);
            }
            if (!session.waiting() && !ReaderActivity.isReading() && safeWindow())
                quickBar.setVisibility(View.VISIBLE);
            resetDismiss(Math.min(60_000L, readingTime));
        });
    }

    private boolean canChangeLocalAnswer(Context display) {
        return localTopic && !compact && turns.canCorrect() && PanelInterrupt.changesEnabled(display)
                && !ReaderActivity.isReading() && session.hasPanelTopic(SystemClock.elapsedRealtime()) && safeWindow();
    }

    private void speakThen(Context display, View card, String text, long timeoutMs,
                           Consumer<ShortDialogue.Topic> change, Consumer<Boolean> after) {
        clearSpeechDeadline();
        int generation = ++promptGeneration;
        if (!speechPausesWake) {
            WakeService.pauseForCommand();
            speechPausesWake = true;
        }
        String id = "jovi-speech-" + generation;
        Consumer<Boolean> finish = completed -> {
            if (generation != promptGeneration || panel != card) return;
            promptGeneration++;
            clearSpeechDeadline();
            indicate(0);
            stopPlayback();
            // Transfer the pause to the new listener before releasing this one.
            // Otherwise the wake worker can briefly reacquire the microphone.
            try {
                if (canShow()) after.accept(completed);
                else close();
            } finally {
                if (speechDeadline == null) releaseSpeechPause();
            }
        };
        Runnable abort = () -> finish.accept(false);
        // Once a correction starts, ignore both onStop and a queued onDone for
        // this utterance. Only the final local result, cancel or timeout may finish.
        Runnable next = () -> { if (!changingAnswer()) finish.accept(true); };
        Runnable playbackFailed = () -> { if (!changingAnswer()) abort.run(); };
        if (speechReady) {
            try {
                speechReady = speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utterance) {}
                @Override public void onDone(String utterance) {
                    if (id.equals(utterance)) handler.postDelayed(next, 300);
                }
                @Override public void onError(String utterance) {
                    if (id.equals(utterance)) handler.post(playbackFailed);
                }
                @Override public void onStop(String utterance, boolean interrupted) {
                    if (id.equals(utterance)) handler.post(playbackFailed);
                }
                }) == TextToSpeech.SUCCESS;
            } catch (RuntimeException unavailable) {
                speechReady = false;
            }
        }
        boolean audible = speak(display, text, id);
        stopSpeech.setVisibility(audible ? View.VISIBLE : View.GONE);
        // A missing or muted TTS engine must not open a confirmation microphone.
        speechDeadline = audible || session.waiting() ? abort : next;
        handler.postDelayed(speechDeadline, audible ? timeoutMs : 650);
        if (audible) {
            indicate(session.waiting() ? R.string.voice_interrupt_prompt : R.string.voice_interrupt_speaking);
            if (!ReaderActivity.isReading()) interruptSpeech.setVisibility(View.VISIBLE);
            if (safeWindow() && PanelInterrupt.mayBegin(PanelInterrupt.enabled(display), session.waiting(),
                    compact, VoiceInput.inUse(), ReaderActivity.isReading(), text))
                listenForStop(display, card, generation, change);
        }
    }

    private void stopPlayback() {
        if (!speechReady || speech == null) return;
        try { speech.stop(); }
        catch (RuntimeException removed) { speechReady = false; }
    }

    private boolean changingAnswer() { return interruptWindow != null && interruptWindow.changing(); }

    // Stopping here never reopens a microphone. A caller who has separately
    // opted in can replace the answer with one of the four local topic IDs.
    private void listenForStop(Context display, View card, int generation, Consumer<ShortDialogue.Topic> change) {
        var mic = new VoiceInput(display, false);
        var window = new PanelInterrupt.Window(SystemClock.elapsedRealtime());
        stopOnly = mic;
        bindMeter(mic);
        interruptWindow = window;
        handler.postDelayed(interruptTimeout, PanelInterrupt.LIMIT_MS);
        java.util.function.BooleanSupplier valid = () -> panel == card && generation == promptGeneration
                && stopOnly == mic && speechDeadline != null;
        java.util.function.BiConsumer<String, Boolean> check = (heard, complete) -> {
            if (!valid.getAsBoolean()) return;
            long now = SystemClock.elapsedRealtime();
            if (!safeWindow()) {
                close();
                return;
            }
            if (compact || !PanelInterrupt.enabled(display) || session.waiting()
                    || ReaderActivity.isReading() || window.left(now) == 0) {
                finishInterrupt();
                return;
            }
            String phrase = WakeAlias.strip(display, heard);
            if (change != null && canChangeLocalAnswer(display) && ShortDialogue.changeStarted(phrase)) {
                if (!complete) {
                    if (window.beginChange(now)) {
                        stopPlayback();
                        indicate(R.string.voice_change_listening);
                        handler.removeCallbacks(interruptTimeout);
                        handler.postDelayed(interruptTimeout, window.left(now));
                    }
                    return;
                }
                var target = ShortDialogue.spokenChange(phrase);
                if (target == null || !turns.consumeCorrection()) {
                    speechDeadline.run();
                    return;
                }
                promptGeneration++;
                clearSpeechDeadline();
                stopPlayback();
                try {
                    change.accept(target);
                } finally {
                    if (speechDeadline == null) releaseSpeechPause();
                }
                return;
            }
            if (PanelInterrupt.stop(phrase, complete)) speechDeadline.run();
        };
        mic.listenCommand(() -> {
            if (!valid.getAsBoolean()) return;
            if (!safeWindow()) {
                close();
                return;
            }
            if (!compact && PanelInterrupt.enabled(display) && !session.waiting() && !ReaderActivity.isReading())
                indicate(change != null && canChangeLocalAnswer(display)
                        ? R.string.voice_change_active : R.string.voice_interrupt_active);
            else finishInterrupt();
        }, heard -> check.accept(heard, false), heard -> {
            check.accept(heard, true);
            if (valid.getAsBoolean()) finishInterrupt();
        }, ignored -> {
            if (valid.getAsBoolean()) finishInterrupt();
        });
    }

    private void finishInterrupt() {
        if (changingAnswer() && speechDeadline != null) speechDeadline.run();
        else endStopOnly();
    }

    private void endStopOnly() {
        handler.removeCallbacks(interruptTimeout);
        interruptWindow = null;
        if (stopOnly == null) return;
        var previous = stopOnly;
        stopOnly = null;
        previous.close();
        if (phase != null && speechDeadline != null) indicate(R.string.voice_interrupt_speaking);
    }

    private void clearSpeechDeadline() {
        endStopOnly();
        if (interruptSpeech != null) interruptSpeech.setVisibility(View.GONE);
        if (speechDeadline != null) handler.removeCallbacks(speechDeadline);
        speechDeadline = null;
        if (stopSpeech != null) stopSpeech.setVisibility(View.GONE);
    }

    private void releaseSpeechPause() {
        if (speechPausesWake) {
            speechPausesWake = false;
            WakeService.resumeWake();
        }
    }

    private boolean speak(Context display, String response, String id) {
        if (!speechReady) return false;
        try {
            for (var voice : SpeechPace.voices(display, speech)) {
                if (speech.setVoice(voice) != TextToSpeech.SUCCESS) continue;
                SpeechPace.apply(display, speech);
                return speech.speak(response, TextToSpeech.QUEUE_FLUSH, SpeechPace.parameters(display), id)
                        == TextToSpeech.SUCCESS;
            }
        } catch (RuntimeException unavailable) {
            // The selected speech engine can disappear while an answer is pending.
            return false;
        }
        return false;
    }

    // The app bundle keeps all language resources installed (app/build.gradle).
    @android.annotation.SuppressLint("AppBundleLocaleChanges")
    private Context localizedContext() {
        if (Build.VERSION.SDK_INT < 33) return context;
        var locales = context.getSystemService(LocaleManager.class).getApplicationLocales();
        if (locales.isEmpty()) return context;
        var config = new Configuration(context.getResources().getConfiguration());
        config.setLocales(locales);
        return context.createConfigurationContext(config);
    }

    private static void showTranscript(TextView transcript, String text) {
        if (text == null || text.trim().isEmpty()) return;
        transcript.setText(text);
        transcript.setContentDescription(transcript.getContext().getString(R.string.panel_heard, text));
        transcript.setVisibility(View.VISIBLE);
    }

    private static TextView label(Context display, int size, int color) {
        var label = new TextView(display);
        label.setTextSize(size);
        label.setTextColor(color);
        return label;
    }

    private GradientDrawable shape(int color, int radius) {
        var shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        return shape;
    }

    private void place(View card, WindowManager.LayoutParams params, int x, int y) {
        var config = context.getResources().getConfiguration();
        int width = dp(config.screenWidthDp);
        int height = dp(config.screenHeightDp);
        if (Build.VERSION.SDK_INT >= 30) {
            var metrics = windows.getCurrentWindowMetrics();
            var insets = metrics.getWindowInsets().getInsets(params.getFitInsetsTypes());
            width = metrics.getBounds().width() - insets.left - insets.right;
            height = metrics.getBounds().height() - insets.top - insets.bottom;
        }
        int limit = Math.max(0,(width - params.width) / 2);
        params.x = Math.max(-limit, Math.min(x, limit));
        params.y = Math.max(0, Math.min(y, height - card.getHeight()));
        try {
            windows.updateViewLayout(card, params);
        } catch (IllegalArgumentException | WindowManager.InvalidDisplayException ignored) {
            close();
        }
    }

    private GradientDrawable shape(int color,int radius,int size) {
        var bg = shape(color,radius);
        bg.setSize(dp(size),dp(size));
        return bg;
    }

    private ImageButton icon(Context display, Icon glyph, int description) {
        var view = new ImageButton(display);
        view.setFilterTouchesWhenObscured(true);
        view.setBackgroundTintList(null);
        view.setPadding(0,0,0,0);
        var disc = WakeIsland.surface(0x29d3eaff,18,display.getResources().getDisplayMetrics().density);
        var bg = new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x5978ebdf), disc, shape(0xffffffff,18));
        view.setBackground(new android.graphics.drawable.InsetDrawable(bg,dp(8)));
        view.setImageDrawable(new WakeIsland.Glyph(display,glyph,19,INK));
        view.setContentDescription(display.getString(description));
        return view;
    }

    private Button button(Context display, int text, int color, int background) {
        Button view = new Button(display);
        view.setFilterTouchesWhenObscured(true);
        view.setAllCaps(false);
        view.setStateListAnimator(null);
        view.setTextSize(13);
        view.setText(text);
        view.setTextColor(color);
        view.setMinHeight(dp(48));
        view.setPadding(dp(8), dp(6), dp(8), dp(6));
        view.setBackgroundTintList(null);
        view.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x4475bbae), shape(background, 14),
                shape(0xffffffff, 14)));
        view.setVisibility(View.GONE);
        return view;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}

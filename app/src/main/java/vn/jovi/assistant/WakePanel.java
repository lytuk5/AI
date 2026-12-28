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
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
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
    private Button followUp;
    private Button stopSpeech;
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
        speech = new TextToSpeech(context, result -> handler.post(() -> {
            speechReady = speech != null && result == TextToSpeech.SUCCESS;
        }));
    }

    boolean canShow() {
        return WakeService.canHearCommand(context) && TikTokService.canShowAssistant();
    }

    boolean show() {
        if (!canShow() || context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) return false;
        close();

        Context display = localizedContext();
        boolean dark = (display.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        int ink = dark ? 0xffeffbff : 0xff112d46;
        int muted = dark ? 0xffbcd3df : 0xff304c60;
        int tint = dark ? 0xff183d48 : 0xffdbf3ee;
        int teal = dark ? 0xff72e5ce : 0xff00675e;
        int onTeal = dark ? 0xff072936 : 0xffffffff;
        var card = new LinearLayout(display) {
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
        card.setPadding(dp(6), dp(4), dp(6), dp(4));
        var surface = shape(dark ? 0xff0d2236 : 0xfff9fcff, 22);
        surface.setStroke(dp(1), dark ? 0xff416273 : 0xffb8d6d7);
        card.setBackground(surface);
        card.setElevation(dp(8));
        String name = AssistantProfile.name(context);
        card.setAccessibilityPaneTitle(name);
        var header = new LinearLayout(display);
        header.setGravity(Gravity.CENTER_VERTICAL);
        var home = icon(display, "↗", R.string.overlay_open, ink);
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
        var toggle = icon(display, "−", R.string.overlay_collapse, teal);
        header.addView(toggle, dp(48), dp(48));
        var exit = icon(display, "×", R.string.wake_close, ink);
        exit.setOnClickListener(view -> { if (panel == card) close(); });
        header.addView(exit, dp(48), dp(48));
        card.addView(header);

        var body = new LinearLayout(display);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(6), 0, dp(6), dp(8));
        var transcript = label(display, 15, ink);
        transcript.setBackground(shape(tint, 14));
        transcript.setPadding(dp(10), dp(8), dp(10), dp(8));
        transcript.setMaxLines(4);
        transcript.setEllipsize(TextUtils.TruncateAt.END);
        transcript.setVisibility(View.GONE);
        body.addView(transcript, -1, -2);
        var status = label(display, 16, muted);
        status.setPadding(dp(4), dp(8), dp(4), dp(10));
        status.setText(R.string.voice_preparing);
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
        body.addView(stop, -1, -2);
        stop.setOnClickListener(view -> {
            if (panel == card && speechDeadline != null) speechDeadline.run();
        });
        var again = button(display, R.string.overlay_again, onTeal, teal);
        var buttonParams = new LinearLayout.LayoutParams(-1, -2);
        buttonParams.topMargin = dp(6);
        body.addView(again, buttonParams);
        again.setOnClickListener(view -> {
            if (panel != card || !again.isShown()) return;
            if (!canShow() || ReaderActivity.isReading() || display.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    != PackageManager.PERMISSION_GRANTED) {
                close();
                return;
            }
            // Discard pending confirmations and the captured page before taking a new command.
            promptGeneration++;
            clearSpeechDeadline();
            if (speechReady) speech.stop();
            releaseSpeechPause();
            if (voice != null) voice.close();
            session.startTurn();
            cancelPendingCommand.run();
            again.setVisibility(View.GONE);
            transcript.setText("");
            transcript.setVisibility(View.GONE);
            status.setText(R.string.voice_preparing);
            answerScroll.scrollTo(0, 0);
            handler.removeCallbacks(dismiss);
            handler.postDelayed(dismiss, 35000);
            voice = new VoiceInput(display, true);
            listen(display, card, transcript, status, activeWindow.getAsInt());
        });

        int screen = context.getResources().getConfiguration().screenWidthDp;
        int expanded = dp(Math.min(336, Math.max(1, screen - 24)));
        var params = new WindowManager.LayoutParams(expanded, -2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.END;
        params.x = dp(12);
        params.y = dp(8);
        if (Build.VERSION.SDK_INT >= 30) params.setFitInsetsTypes(WindowInsets.Type.systemBars()
                | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
        params.setTitle("Jovi wake panel");
        toggle.setOnClickListener(view -> {
            if (panel != card) return;
            boolean compact = answerScroll.getVisibility() == View.VISIBLE;
            answerScroll.setVisibility(compact ? View.GONE : View.VISIBLE);
            home.setVisibility(compact ? View.GONE : View.VISIBLE);
            toggle.setText(compact ? "+" : "−");
            toggle.setContentDescription(display.getString(compact
                    ? R.string.overlay_expand : R.string.overlay_collapse));
            params.width = compact ? Math.min(dp(216), expanded) : expanded;
            place(card, params, params.x, params.y);
        });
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
                        if (moving) place(card, params, x + (getLayoutDirection() == View.LAYOUT_DIRECTION_RTL ? 1 : -1) * Math.round(dx), y + Math.round(dy));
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
        var title = label(display, 17, ink);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        handle.addView(title, -1, -1);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setPadding(dp(8), 0, 0, 0);
        title.setText(display.getString(R.string.drag_name, name));
        handle.setContentDescription(display.getString(R.string.overlay_move, name));
        handle.setFocusable(true);
        handle.setFilterTouchesWhenObscured(true);
        header.addView(handle, 0, new LinearLayout.LayoutParams(0, dp(48), 1));
        handle.setOnClickListener(view -> toggle.performClick());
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
        followUp = again;
        stopSpeech = stop;
        session.onInvalidated(this::close);
        var filter = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(screenOff, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            context.registerReceiver(screenOff, filter);
        }
        screenReceiverRegistered = true;
        voice = new VoiceInput(display, true);
        handler.postDelayed(dismiss, 35000);
        listen(display, card, transcript, status, activeWindow.getAsInt());
        return true;
    }

    private void listen(Context display, View card, TextView transcript, TextView status, int windowId) {
        // A follow-up confirmation must use the page captured before the first utterance.
        if (session.waiting()) voice = new VoiceInput(display, false);
        boolean readingAtStart = ReaderActivity.isReading();
        VoiceInput source = voice;
        if (windowId < 0 || !canShow()) {
            close();
            return;
        }
        Runnable ready = () -> {
            if (voice == source && panel == card && !session.waiting()) status.setText(R.string.listening);
        };
        Consumer<String> result = text -> {
            if (panel != card || voice != source) return;
            followUp.setVisibility(View.GONE);
            if (!canShow()) {
                close();
                return;
            }
            showTranscript(transcript, text);
            String reply = CommandParser.command(text);
            if (restrictToReadingStop(readingAtStart, ReaderActivity.isReading())) {
                if (ReaderActivity.isStopCommand(reply) || CommandParser.isCancel(reply)) {
                    ReaderActivity.run(display, "stop reading", response -> respond(display, card, status, response));
                } else {
                    close();
                }
                return;
            }
            handler.removeCallbacks(dismiss);
            handler.postDelayed(dismiss, 15000);
            session.receive(display, text, prompt -> {
                if (panel != card || !canShow()) {
                    close();
                    return;
                }
                status.setText(prompt);
                followUp.setVisibility(View.VISIBLE);
                handler.removeCallbacks(dismiss);
                handler.postDelayed(dismiss, session.promptTimeout());
                speakThen(display, card, prompt, 30000,
                        () -> listen(display, card, transcript, status, windowId));
            }, response -> respond(display, card, status, response),
                    prompt -> askGemini(display, card, status, prompt),
                    confirmed -> commands.run(display, windowId, confirmed,
                            response -> respond(display, card, status, response),
                            prompt -> askGemini(display, card, status, prompt)));
        };
        Consumer<String> failure = error -> {
            if (panel != card || voice != source) return;
            session.clear();
            respond(display, card, status, error);
        };
        // Android's PREFER_OFFLINE is advisory. Never give a follow-up or dictated reply
        // to the system provider, even if it is enabled for initial commands.
        if (useSystemSpeech(WakeAlias.systemSpeechEnabled(display), session.waiting(), readingAtStart)) {
            source.listenInPanel(ready, text -> {
                if (voice == source && panel == card) showTranscript(transcript, text);
            }, result, failure);
        } else {
            source.listen(ready, result, failure);
        }
    }

    static boolean useSystemSpeech(boolean enabled, boolean waiting, boolean reading) {
        return enabled && !waiting && !reading;
    }

    static boolean restrictToReadingStop(boolean readingAtStart, boolean readingNow) {
        return readingAtStart || readingNow;
    }

    void close() {
        if (question != null) {
            question.cancel(true);
            question = null;
        }
        session.clear();
        promptGeneration++;
        clearSpeechDeadline();
        followUp = null;
        stopSpeech = null;
        handler.removeCallbacks(dismiss);
        if (speechReady) speech.stop();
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

    private void askGemini(Context display, View card, TextView status, String prompt) {
        if (panel != card || !canShow()) return;
        boolean online = GeminiQuestion.usesNetwork(prompt);
        if (online && !QuestionSettings.onlineEnabled(display)) {
            respond(display, card, status, display.getString(R.string.online_disabled));
            return;
        }
        if (question != null) question.cancel(true);
        status.setText(online ? R.string.ai_waiting : R.string.local_thinking);
        handler.removeCallbacks(dismiss);
        handler.postDelayed(dismiss, 40000);
        question = GeminiQuestion.ask(display, handler, prompt, response -> {
            if (panel != card) return;
            question = null;
            if (!canShow() || (online && !QuestionSettings.onlineEnabled(display))) {
                close();
                return;
            }
            respond(display, card, status, response.text());
        });
    }

    void destroy() {
        close();
        if (speech != null) speech.shutdown();
        speech = null;
        speechReady = false;
    }

    private void respond(Context display, View card, TextView status, String response) {
        if (panel != card || !canShow()) return;
        followUp.setVisibility(View.GONE);
        status.setText(response);
        handler.removeCallbacks(dismiss);
        long readingTime = Math.min(120000L, Math.max(15000L, response.length() * 95L));
        speakThen(display, card, GeminiQuestion.spokenAnswer(response), readingTime, () -> {
            if (!session.waiting() && !ReaderActivity.isReading()) followUp.setVisibility(View.VISIBLE);
            handler.removeCallbacks(dismiss);
            handler.postDelayed(dismiss, Math.min(60000L, readingTime));
        });
    }

    private void speakThen(Context display, View card, String text, long timeoutMs, Runnable after) {
        clearSpeechDeadline();
        int generation = ++promptGeneration;
        if (!speechPausesWake) {
            WakeService.pauseForCommand();
            speechPausesWake = true;
        }
        String id = "jovi-speech-" + generation;
        Runnable next = () -> {
            if (generation != promptGeneration || panel != card) return;
            promptGeneration++;
            clearSpeechDeadline();
            if (speechReady) speech.stop();
            releaseSpeechPause();
            if (canShow()) after.run();
            else close();
        };
        if (speechReady) {
            speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utterance) {}
                @Override public void onDone(String utterance) { if (id.equals(utterance)) handler.postDelayed(next, 180); }
                @Override public void onError(String utterance) { if (id.equals(utterance)) handler.post(next); }
            });
        }
        speechDeadline = next;
        boolean audible = speak(display, text, id);
        stopSpeech.setVisibility(audible ? View.VISIBLE : View.GONE);
        handler.postDelayed(next, audible ? timeoutMs : 1200);
    }

    private void clearSpeechDeadline() {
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
        params.x = Math.max(0, Math.min(x, width - params.width));
        params.y = Math.max(0, Math.min(y, height - card.getHeight()));
        try {
            windows.updateViewLayout(card, params);
        } catch (IllegalArgumentException | WindowManager.InvalidDisplayException ignored) {
            close();
        }
    }

    private Button icon(Context display, String glyph, int description, int color) {
        Button view = button(display, description, color, 0);
        view.setText(glyph);
        view.setTextSize(23);
        view.setPadding(0, 0, 0, 0);
        view.setVisibility(View.VISIBLE);
        view.setContentDescription(display.getString(description));
        return view;
    }

    private Button button(Context display, int text, int color, int background) {
        Button view = new Button(display);
        view.setFilterTouchesWhenObscured(true);
        view.setAllCaps(false);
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

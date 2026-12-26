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
        var card = new LinearLayout(display);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), 0, dp(12), dp(12));
        card.setBackground(shape(0xfff4f8f6, 20));
        card.setElevation(dp(8));
        card.setAccessibilityPaneTitle(display.getString(R.string.app_name));

        var header = new LinearLayout(display);
        header.setGravity(Gravity.CENTER_VERTICAL);
        var title = label(display, 16, 0xff172d29);
        title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        title.setText(R.string.app_name);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        var closeButton = new Button(display);
        closeButton.setText("×");
        closeButton.setTextSize(22);
        closeButton.setTextColor(0xff172d29);
        closeButton.setBackgroundColor(android.graphics.Color.TRANSPARENT);
        closeButton.setPadding(0, 0, 0, 0);
        closeButton.setContentDescription(display.getString(R.string.wake_close));
        closeButton.setOnClickListener(view -> close());
        header.addView(closeButton, new LinearLayout.LayoutParams(dp(48), dp(48)));
        card.addView(header);

        var transcript = label(display, 15, 0xff172d29);
        transcript.setBackground(shape(0xffe0f0e8, 14));
        transcript.setPadding(dp(10), dp(8), dp(10), dp(8));
        transcript.setMaxLines(4);
        transcript.setEllipsize(TextUtils.TruncateAt.END);
        transcript.setVisibility(View.GONE);
        card.addView(transcript, new LinearLayout.LayoutParams(-1, -2));

        var status = label(display, 15, 0xff405953);
        status.setPadding(0, dp(6), 0, 0);
        status.setText(display.getString(R.string.voice_preparing));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        var answerScroll = new android.widget.ScrollView(display) {
            @Override protected void onMeasure(int width, int height) {
                int limit = MeasureSpec.getMode(height) == MeasureSpec.UNSPECIFIED
                        ? dp(184) : Math.min(MeasureSpec.getSize(height), dp(184));
                super.onMeasure(width, MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST));
            }
        };
        answerScroll.addView(status);
        card.addView(answerScroll, new LinearLayout.LayoutParams(-1, -2));

        int screen = context.getResources().getConfiguration().screenWidthDp;
        var params = new WindowManager.LayoutParams(dp(Math.min(272, Math.max(1, screen - 24))), -2,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_SECURE,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.END;
        params.x = dp(12);
        params.y = dp(8);
        if (Build.VERSION.SDK_INT >= 30) params.setFitInsetsTypes(WindowInsets.Type.systemBars()
                | WindowInsets.Type.displayCutout());
        params.setTitle("Jovi wake panel");
        try {
            windows.addView(card, params);
        } catch (WindowManager.BadTokenException | WindowManager.InvalidDisplayException failure) {
            android.util.Log.w("Jovi", "Could not show wake panel", failure);
            return false;
        }

        panel = card;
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
        voice.listenInPanel(() -> { if (!session.waiting()) status.setText(display.getString(R.string.listening)); }, text -> showTranscript(transcript, text),
                text -> {
                    if (panel != card) return;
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
                        handler.removeCallbacks(dismiss);
                        handler.postDelayed(dismiss, session.promptTimeout());
                        speakThen(display, card, prompt, 30000,
                                () -> listen(display, card, transcript, status, windowId));
                    }, response -> respond(display, card, status, response),
                            prompt -> askGemini(display, card, status, prompt),
                            confirmed -> commands.run(display, windowId, confirmed,
                                    response -> respond(display, card, status, response),
                                    prompt -> askGemini(display, card, status, prompt)));
                }, error -> {
                    if (panel != card) return;
                    session.clear();
                    respond(display, card, status, error);
                });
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
            if (attached.isAttachedToWindow()) windows.removeView(attached);
        }
    }

    private void askGemini(Context display, View card, TextView status, String prompt) {
        if (GeminiQuestion.usesNetwork(prompt) && !QuestionSettings.onlineEnabled(display)) {
            respond(display, card, status, display.getString(R.string.online_disabled));
            return;
        }
        status.setText(GeminiQuestion.usesNetwork(prompt) ? R.string.ai_waiting : R.string.local_thinking);
        handler.removeCallbacks(dismiss);
        handler.postDelayed(dismiss, 40000);
        question = GeminiQuestion.ask(display, handler, prompt, answer -> {
            question = null;
            respond(display, card, status, answer);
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
        status.setText(response);
        handler.removeCallbacks(dismiss);
        long readingTime = Math.min(120000L, Math.max(15000L, response.length() * 95L));
        speakThen(display, card, GeminiQuestion.spokenAnswer(response), readingTime, () -> {
            handler.removeCallbacks(dismiss);
            handler.postDelayed(dismiss, Math.min(60000L, readingTime));
        });
    }

    private void speakThen(Context display, View card, String text, long timeoutMs, Runnable after) {
        int generation = ++promptGeneration;
        if (!speechPausesWake) {
            WakeService.pauseForCommand();
            speechPausesWake = true;
        }
        String id = "jovi-speech-" + generation;
        Runnable next = () -> {
            if (generation != promptGeneration || panel != card) return;
            promptGeneration++;
            if (speechReady) speech.stop();
            releaseSpeechPause();
            if (canShow()) after.run();
        };
        if (speechReady) {
            speech.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utterance) {}
                @Override public void onDone(String utterance) { if (id.equals(utterance)) handler.postDelayed(next, 180); }
                @Override public void onError(String utterance) { if (id.equals(utterance)) handler.post(next); }
            });
        }
        handler.postDelayed(next, speak(display, text, id) ? timeoutMs : 1200);
    }

    private void releaseSpeechPause() {
        if (speechPausesWake) {
            speechPausesWake = false;
            WakeService.resumeWake();
        }
    }

    private boolean speak(Context display, String response, String id) {
        if (!speechReady) return false;
        var voices = speech.getVoices();
        if (voices == null) return false;
        String language = display.getResources().getConfiguration().getLocales().get(0).getLanguage();
        for (var voice : voices) {
            if (!voice.isNetworkConnectionRequired() && voice.getLocale().getLanguage().equals(language)
                    && speech.setVoice(voice) == TextToSpeech.SUCCESS) {
                return speech.speak(response, TextToSpeech.QUEUE_FLUSH, null, id) == TextToSpeech.SUCCESS;
            }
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

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}

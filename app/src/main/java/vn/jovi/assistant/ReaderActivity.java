package vn.jovi.assistant;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.ScrollView;

import java.io.InputStreamReader;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

public final class ReaderActivity extends Activity {
    private static final String MESSAGE = "message";
    private static final int PICK_FILE = 1;
    private static final int MAX_CHARS = 100_000;
    private static WeakReference<ReaderActivity> foreground = new WeakReference<>(null);
    private TextToSpeech engine;
    private TextView status;
    private int statusMessage;
    private Button retry;
    private Button close;
    private Button notificationSettings;
    private Button previewMessage;
    private AlertDialog previewDialog;
    private MessageNotifications.Read reading;
    private WeakReference<MessageNotifications.Read> completed = new WeakReference<>(null);
    private String utterance;
    private boolean waitingForNotificationAccess;
    private boolean initialized;
    private boolean ready;
    private boolean resumed;
    private boolean chooseFile;
    private boolean loading;
    private String text;
    private int position;
    private volatile int generation;

    static boolean isReading() {
        ReaderActivity current = foreground.get();
        return current != null && current.ready && current.text != null && current.position > 0;
    }

    static boolean isStopCommand(String command) {
        return switch (CommandParser.foldAccents(command)) {
            case "dung doc", "ngung doc", "stop reading" -> true;
            default -> false;
        };
    }

    private static boolean messageCommand(String command) {
        return switch (command) {
            case "đọc tin nhắn", "đọc tin mới nhất", "doc tin moi nhat", "đọc tin nhắn mới", "doc tin nhan moi",
                    "đọc tin vừa nhận", "doc tin vua nhan", "doc tin nhan", "doc tin nhan moi nhat", "read latest messages",
                    "đọc tin nhắn vừa nhận", "đọc tin nhắn mới nhất", "read latest message" -> true;
            default -> false;
        };
    }

    static boolean handles(String command) {
        return isStopCommand(command) || messageCommand(command) || switch (command) {
            case "đọc tệp", "đọc tệp văn bản", "đọc file", "đọc văn bản", "read text file",
                    "read a text file", "read file" -> true;
            default -> false;
        };
    }

    static boolean run(Context context, String phrase, Consumer<String> feedback) {
        String command = CommandParser.command(phrase);
        if (isStopCommand(command)) {
            ReaderActivity current = foreground.get();
            if (current != null) current.stop();
            MessageNotifications.clearReplyTarget();
            feedback.accept(context.getString(R.string.command_cancelled));
            return true;
        }
        if (!handles(command)) return false;
        MessageNotifications.clearReplyTarget();
        boolean message = messageCommand(command);
        if (!WakeService.canHearCommand(context)) {
            feedback.accept(context.getString(R.string.wake_unlock));
            return true;
        }
        Intent intent = new Intent(context, ReaderActivity.class).putExtra(MESSAGE, message);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            context.startActivity(intent);
        } catch (ActivityNotFoundException | SecurityException error) {
            feedback.accept(context.getString(R.string.reader_error));
        }
        return true;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        var column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        int padding = (int) (24 * getResources().getDisplayMetrics().density);
        column.setPadding(padding, padding, padding, padding);
        status = new TextView(this);
        setStatus(R.string.reader_loading);
        column.addView(status);
        var stopButton = new Button(this);
        stopButton.setText(R.string.reader_stop);
        stopButton.setOnClickListener(view -> stop());
        column.addView(stopButton);
        retry = new Button(this);
        retry.setText(R.string.reader_retry);
        retry.setVisibility(View.GONE);
        retry.setOnClickListener(view -> beginReading());
        column.addView(retry);
        notificationSettings = new Button(this);
        notificationSettings.setText(R.string.reader_setup);
        notificationSettings.setVisibility(View.GONE);
        notificationSettings.setOnClickListener(view -> {
            try {
                startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS));
            } catch (ActivityNotFoundException | SecurityException error) {
                setStatus(R.string.reader_permission);
            }
        });
        column.addView(notificationSettings);
        previewMessage = new Button(this);
        previewMessage.setText(R.string.reader_preview_message);
        previewMessage.setFilterTouchesWhenObscured(true);
        previewMessage.setVisibility(View.GONE);
        previewMessage.setOnClickListener(view -> showPreview());
        column.addView(previewMessage);
        close = new Button(this);
        close.setText(android.R.string.cancel);
        close.setOnClickListener(view -> {
            if (statusMessage != R.string.command_done) stop();
            finish();
        });
        column.addView(close);
        var scroll = new ScrollView(this);
        scroll.addView(column);
        setContentView(scroll);

        if (!PolicyConsent.accepted(this)) {
            finish();
            return;
        }
        try {
            engine = new TextToSpeech(this, result -> status.post(() -> initialize(result)));
        } catch (RuntimeException unavailable) {
            initialized = true;
        }
        if (state == null) beginReading();
        else if (state.getBoolean("waiting_for_notification_access")) showNotificationSetup();
        else {
            setStatus(state.getInt("reader_status", R.string.command_cancelled));
            if (statusMessage == R.string.reader_no_voice && isMessage()) previewMessage.setVisibility(View.VISIBLE);
            retry.setVisibility(state.getBoolean("reader_retry_visible", true) ? View.VISIBLE : View.GONE);
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putBoolean("waiting_for_notification_access", waitingForNotificationAccess);
        boolean interrupted = statusMessage == R.string.reader_loading || statusMessage == R.string.reader_speaking;
        state.putInt("reader_status", interrupted ? R.string.command_cancelled : statusMessage);
        state.putBoolean("reader_retry_visible", interrupted || retry.getVisibility() == View.VISIBLE);
    }

    private boolean isMessage() { return getIntent().getBooleanExtra(MESSAGE, false); }

    private void beginReading() {
        MessageNotifications.clearReplyTarget();
        completed.clear();
        previewMessage.setVisibility(View.GONE);
        if (!WakeService.canHearCommand(this)) {
            setStatus(R.string.wake_unlock);
            retry.setVisibility(View.VISIBLE);
            return;
        }
        retry.setVisibility(View.GONE);
        notificationSettings.setVisibility(View.GONE);
        waitingForNotificationAccess = false;
        position = 0;
        setStatus(R.string.reader_loading);
        if (isMessage()) {
            if (!MessageNotifications.available()) {
                showNotificationSetup();
            } else {
                reading = MessageNotifications.latest(this::invalidated);
                text = reading == null ? null : reading.text();
                if (text == null) {
                    setStatus(R.string.reader_no_message);
                    retry.setVisibility(View.VISIBLE);
                } else speakNext();
            }
        } else if (resumed) openFile();
        else chooseFile = true;
    }

    // Reading failed. Only a fresh, deliberately opened preview can enable a reply now.
    private void noVoice() {
        stop();
        setStatus(R.string.reader_no_voice);
        if (isMessage()) previewMessage.setVisibility(View.VISIBLE);
    }

    private void invalidated() {
        if (reading == null) return;
        reading = null;
        stop();
        setStatus(R.string.reader_changed);
    }

    private void showPreview() {
        if (!resumed || isFinishing() || !isMessage() || !WakeService.canHearCommand(this)) return;
        if (!MessageNotifications.available()) {
            previewMessage.setVisibility(View.GONE);
            showNotificationSetup();
            return;
        }
        var selected = MessageNotifications.latest(this::invalidated);
        if (selected == null) {
            setStatus(R.string.reader_no_message);
            retry.setVisibility(View.VISIBLE);
            return;
        }
        reading = selected;
        var content = new TextView(this);
        int inset = Math.round(20 * getResources().getDisplayMetrics().density);
        content.setPadding(inset, inset, inset, inset);
        content.setTextSize(17);
        content.setText(selected.text());
        var scroll = new ScrollView(this);
        scroll.addView(content);
        var builder = new AlertDialog.Builder(this).setTitle(R.string.reader_preview_message)
                .setView(scroll).setNegativeButton(android.R.string.cancel, null);
        if (selected.endpoint() != null) {
            builder.setPositiveButton(getString(R.string.reader_select_recipient, selected.conversation()), (d, i) -> {
                if (resumed && !isFinishing() && reading == selected && MessageNotifications.complete(selected)) {
                    reading = null;
                    finish();
                }
            });
        }
        var dialog = builder.create();
        previewDialog = dialog;
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(ignored -> {
            if (previewDialog == dialog) previewDialog = null;
            if (reading == selected) discardPending();
        });
        dialog.show();
        if (selected.endpoint() != null) {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setFilterTouchesWhenObscured(true);
        }
    }

    private void showNotificationSetup() {
        waitingForNotificationAccess = true;
        setStatus(R.string.reader_permission);
        notificationSettings.setVisibility(View.VISIBLE);
        retry.setVisibility(View.VISIBLE);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        foreground = new WeakReference<>(this);
        // Granting notification access does not automatically speak a private message.
        if (waitingForNotificationAccess && MessageNotifications.available()) {
            showStopped();
            previewMessage.setVisibility(View.VISIBLE);
        } else if (chooseFile) {
            chooseFile = false;
            openFile();
        } else {
            speakNext();
        }
    }

    private void openFile() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain");
        try {
            startActivityForResult(picker, PICK_FILE);
        } catch (ActivityNotFoundException | SecurityException error) {
            setStatus(R.string.reader_error);
            retry.setVisibility(View.VISIBLE);
        }
    }

    @Override protected void onPause() {
        resumed = false;
        if (foreground.get() == this) foreground.clear();
        if (text != null || loading || reading != null) stop();
        super.onPause();
    }

    @Override protected void onDestroy() {
        generation++;
        utterance = null;
        discardPending();
        try {
            if (engine != null) engine.shutdown();
        } catch (RuntimeException disconnected) {
            // A failed speech service must not keep the activity alive.
        }
        super.onDestroy();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FILE) return;
        Uri uri = data == null ? null : data.getData();
        if (!WakeService.canHearCommand(this) || result != RESULT_OK || uri == null || !"content".equals(uri.getScheme())) {
            finish();
            return;
        }
        int session = ++generation;
        loading = true;
        retry.setVisibility(View.GONE);
        setStatus(R.string.reader_loading);
        new Thread(() -> load(uri, session), "jovi-text-reader").start();
    }

    private void load(Uri uri, int session) {
        try (var stream = getContentResolver().openInputStream(uri)) {
            if (stream == null) throw new java.io.IOException("No document stream");
            var reader = new InputStreamReader(stream, StandardCharsets.UTF_8.newDecoder());
            var body = new StringBuilder();
            char[] buffer = new char[4096];
            int count;
            while (session == generation && (count = reader.read(buffer)) != -1) {
                if (body.length() + count > MAX_CHARS) throw new java.io.IOException("Document too large");
                body.append(buffer, 0, count);
            }
            if (session != generation) return;
            String loaded = body.toString().trim();
            if (loaded.startsWith("\uFEFF")) loaded = loaded.substring(1).trim();
            String document = loaded;
            status.post(() -> {
                if (session != generation || isFinishing()) return;
                loading = false;
                if (document.isEmpty()) {
                    setStatus(R.string.reader_empty);
                    retry.setVisibility(View.VISIBLE);
                }
                else {
                    text = document;
                    speakNext();
                }
            });
        } catch (java.io.IOException | RuntimeException error) {
            status.post(() -> {
                if (session == generation && !isFinishing()) {
                    loading = false;
                    setStatus(R.string.reader_error);
                    retry.setVisibility(View.VISIBLE);
                }
            });
        }
    }

    private void initialize(int result) {
        if (isDestroyed() || isFinishing()) return;
        initialized = true;
        try {
            configureVoice(result);
        } catch (RuntimeException unavailable) {
            ready = false;
        }
        speakNext();
    }

    private void configureVoice(int result) {
        var voices = result == TextToSpeech.SUCCESS ? engine.getVoices() : null;
        if (voices != null) {
            String language = getResources().getConfiguration().getLocales().get(0).getLanguage();
            for (var voice : voices) {
                if (voice != null && !voice.isNetworkConnectionRequired() && voice.getLocale().getLanguage().equals(language)
                        && engine.setVoice(voice) == TextToSpeech.SUCCESS) {
                    ready = true;
                    break;
                }
            }
        }
        int listener = engine.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) {
                status.post(() -> {
                    if (id == null || !id.equals(utterance)) return;
                    utterance = null;
                    speakNext();
                });
            }
            @Override public void onError(String id) {
                status.post(() -> { if (id != null && id.equals(utterance)) noVoice(); });
            }
            @Override public void onStop(String id, boolean interrupted) {
                status.post(() -> { if (id != null && id.equals(utterance)) stop(); });
            }
        });
        if (listener != TextToSpeech.SUCCESS) ready = false;
    }

    private void speakNext() {
        if (!resumed || text == null || utterance != null || isFinishing()) return;
        if (!WakeService.canHearCommand(this) || foreground.get() != this) {
            stop();
            return;
        }
        if (!ready) {
            if (initialized) noVoice();
            return;
        }
        if (position == text.length()) {
            // End of the last chunk is reached only from its matching onDone callback.
            if (reading != null && !MessageNotifications.complete(reading)) {
                invalidated();
                return;
            }
            completed = new WeakReference<>(reading);
            reading = null;
            text = null;
            setStatus(R.string.command_done);
            return;
        }
        if (reading != null && !MessageNotifications.current(reading)) {
            invalidated();
            return;
        }
        int end = Math.min(position + 900, text.length());
        if (end < text.length()) {
            int split = text.lastIndexOf(' ', end);
            if (split > position) end = split + 1;
            else if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        }
        setStatus(R.string.reader_speaking);
        // Reusing one utterance ID for all chunks makes a late callback look like completion.
        utterance = Integer.toString(++generation);
        try {
            if (engine.speak(text.substring(position, end), TextToSpeech.QUEUE_FLUSH, null,
                    utterance) == TextToSpeech.SUCCESS) {
                position = end;
                return;
            }
        } catch (RuntimeException unavailable) {
            ready = false;
        }
        noVoice();
    }

    private void discardPending() {
        var pending = reading;
        reading = null;
        MessageNotifications.discard(pending);
        if (previewDialog != null) {
            previewDialog.dismiss();
            previewDialog = null;
        }
    }

    private void stop() {
        generation++;
        utterance = null;
        discardPending();
        MessageNotifications.discard(completed.get());
        completed.clear();
        previewMessage.setVisibility(View.GONE);
        loading = false;
        text = null;
        try { if (engine != null) engine.stop(); } catch (RuntimeException unavailable) { ready = false; }
        showStopped();
    }

    private void setStatus(int message) {
        statusMessage = message;
        status.setText(message);
        if (close != null) close.setText(message == R.string.command_done ? R.string.reader_close : android.R.string.cancel);
    }

    private void showStopped() {
        waitingForNotificationAccess = false;
        notificationSettings.setVisibility(View.GONE);
        setStatus(R.string.command_cancelled);
        retry.setVisibility(View.VISIBLE);
    }
}

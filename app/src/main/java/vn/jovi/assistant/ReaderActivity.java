package vn.jovi.assistant;

import android.app.Activity;
import android.app.KeyguardManager;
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
    private Button notificationSettings;
    private boolean waitingForNotificationAccess;
    private boolean initialized;
    private boolean ready;
    private boolean resumed;
    private boolean chooseFile;
    private boolean loading;
    private String text;
    private int position;
    private int generation;

    static boolean isReading() {
        ReaderActivity current = foreground.get();
        return current != null && current.ready && current.text != null && current.position > 0;
    }

    static boolean isStopCommand(String command) {
        return command.equals("dừng đọc") || command.equals("ngừng đọc") || command.equals("stop reading");
    }

    static boolean run(Context context, String phrase, Consumer<String> feedback) {
        String command = CommandParser.command(phrase);
        if (isStopCommand(command)) {
            ReaderActivity current = foreground.get();
            if (current != null) current.stop();
            feedback.accept(context.getString(R.string.command_cancelled));
            return true;
        }
        boolean message = switch (command) {
            case "đọc tin nhắn", "đọc tin nhắn vừa nhận", "đọc tin nhắn mới nhất", "read latest message" -> true;
            default -> false;
        };
        if (!message && !command.equals("đọc tệp") && !command.equals("đọc file")
                && !command.equals("đọc văn bản") && !command.equals("read file")) return false;
        if (context.getSystemService(KeyguardManager.class).isKeyguardLocked()) {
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
            } catch (ActivityNotFoundException error) {
                setStatus(R.string.reader_permission);
            }
        });
        column.addView(notificationSettings);
        var close = new Button(this);
        close.setText(android.R.string.cancel);
        close.setOnClickListener(view -> finish());
        column.addView(close);
        setContentView(column);

        engine = new TextToSpeech(this, result -> status.post(() -> initialize(result)));
        if (state == null) beginReading();
        else if (state.getBoolean("waiting_for_notification_access")) showNotificationSetup();
        else {
            setStatus(state.getInt("reader_status", R.string.command_cancelled));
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

    private void beginReading() {
        if (getSystemService(KeyguardManager.class).isKeyguardLocked()) {
            setStatus(R.string.wake_unlock);
            retry.setVisibility(View.VISIBLE);
            return;
        }
        retry.setVisibility(View.GONE);
        notificationSettings.setVisibility(View.GONE);
        waitingForNotificationAccess = false;
        position = 0;
        setStatus(R.string.reader_loading);
        if (getIntent().getBooleanExtra(MESSAGE, false)) {
            if (!MessageNotifications.available()) {
                showNotificationSetup();
            } else {
                text = MessageNotifications.latest();
                if (text == null) {
                    setStatus(R.string.reader_no_message);
                    retry.setVisibility(View.VISIBLE);
                } else speakNext();
            }
        } else if (resumed) openFile();
        else chooseFile = true;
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
        if (waitingForNotificationAccess && MessageNotifications.available()) beginReading();
        else if (chooseFile) {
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
        } catch (ActivityNotFoundException error) {
            setStatus(R.string.reader_error);
            retry.setVisibility(View.VISIBLE);
        }
    }

    @Override protected void onPause() {
        resumed = false;
        if (foreground.get() == this) foreground.clear();
        if (text != null || loading) stop();
        super.onPause();
    }

    @Override protected void onDestroy() {
        generation++;
        engine.shutdown();
        super.onDestroy();
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK_FILE) return;
        Uri uri = data == null ? null : data.getData();
        if (result != RESULT_OK || uri == null || !"content".equals(uri.getScheme())) {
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
            while ((count = reader.read(buffer)) != -1) {
                if (body.length() + count > MAX_CHARS) throw new java.io.IOException("Document too large");
                body.append(buffer, 0, count);
            }
            String loaded = body.toString().trim();
            if (loaded.startsWith("\uFEFF")) loaded = loaded.substring(1).trim();
            String document = loaded;
            status.post(() -> {
                if (session != generation || isFinishing()) return;
                loading = false;
                if (document.isEmpty()) setStatus(R.string.reader_empty);
                else {
                    text = document;
                    speakNext();
                }
            });
        } catch (java.io.IOException | SecurityException error) {
            status.post(() -> {
                if (session == generation && !isFinishing()) {
                    loading = false;
                    setStatus(R.string.reader_error);
                }
            });
        }
    }

    private void initialize(int result) {
        if (isDestroyed()) return;
        initialized = true;
        if (result == TextToSpeech.SUCCESS && engine.getVoices() != null) {
            String language = getResources().getConfiguration().getLocales().get(0).getLanguage();
            for (var voice : engine.getVoices()) {
                if (!voice.isNetworkConnectionRequired() && voice.getLocale().getLanguage().equals(language)
                        && engine.setVoice(voice) == TextToSpeech.SUCCESS) {
                    ready = true;
                    break;
                }
            }
        }
        engine.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) {}
            @Override public void onDone(String id) {
                status.post(() -> { if (id.equals(Integer.toString(generation))) speakNext(); });
            }
            @Override public void onError(String id) {
                status.post(() -> {
                    if (id.equals(Integer.toString(generation))) {
                        stop();
                        setStatus(R.string.reader_no_voice);
                    }
                });
            }
        });
        if (!ready && status.getText().equals(getText(R.string.reader_loading))) {
            setStatus(R.string.reader_no_voice);
        }
        speakNext();
    }

    private void speakNext() {
        if (!resumed || text == null || getSystemService(KeyguardManager.class).isKeyguardLocked()) return;
        if (!ready) {
            if (initialized) setStatus(R.string.reader_no_voice);
            return;
        }
        if (position == text.length()) {
            text = null;
            setStatus(R.string.command_done);
            return;
        }
        int end = Math.min(position + 900, text.length());
        if (end < text.length()) {
            int split = text.lastIndexOf(' ', end);
            if (split > position) end = split + 1;
            else if (Character.isHighSurrogate(text.charAt(end - 1))) end--;
        }
        setStatus(R.string.reader_speaking);
        if (engine.speak(text.substring(position, end), TextToSpeech.QUEUE_FLUSH, null,
                Integer.toString(generation)) == TextToSpeech.ERROR) {
            stop();
            setStatus(R.string.reader_no_voice);
        } else {
            position = end;
        }
    }

    private void stop() {
        generation++;
        loading = false;
        text = null;
        engine.stop();
        showStopped();
    }

    private void setStatus(int message) {
        statusMessage = message;
        status.setText(message);
    }

    private void showStopped() {
        waitingForNotificationAccess = false;
        notificationSettings.setVisibility(View.GONE);
        setStatus(R.string.command_cancelled);
        retry.setVisibility(View.VISIBLE);
    }
}

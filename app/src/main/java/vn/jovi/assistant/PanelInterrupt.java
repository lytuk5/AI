package vn.jovi.assistant;

import android.content.Context;
import android.widget.CheckBox;

import java.util.Set;

/** Stop-only by default. Changing the current local answer needs a separate opt-in. */
final class PanelInterrupt {
    static final long LIMIT_MS = 12_000L;
    private static final String KEY = "stop_while_reading_v1";
    private static final String CHANGE_KEY = "change_local_answer_v1";
    private static final Set<String> STOPS = Set.of(
            "dung lai", "dung lai di", "thoi bo di", "thoi dung lai", "ngung doc",
            "ngung lai", "dung doc", "dung noi", "thoi duoc roi", "stop", "stop reading",
            "stop speaking", "please stop", "ngung noi", "ngung doc di", "dung doc di",
            "thoi dung doc", "thoi khong doc nua", "dung doc nua", "dung noi nua",
            "thoi dung doc nua", "du roi cam on", "dung lai nhe", "dung lai nha",
            "dung lai giup minh", "dung lai giup toi", "im lang", "stop please",
            "please stop reading", "stop reading please", "that's enough", "that’s enough");
    private PanelInterrupt() {}

    static boolean enabled(Context context) {
        return context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE).edit().putBoolean(KEY, enabled).apply();
    }

    static void bindCorrections(Context context, CheckBox box, CheckBox ongoing, CheckBox interrupt) {
        var preferences = context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE);
        Runnable update = () -> {
            boolean parents = ongoing.isChecked() && interrupt.isChecked();
            box.setEnabled(parents);
            if (!parents) preferences.edit().remove(CHANGE_KEY).apply();
            box.setChecked(parents && preferences.getBoolean(CHANGE_KEY, false));
        };
        ongoing.setOnCheckedChangeListener((v, value) -> update.run());
        interrupt.setOnCheckedChangeListener((v, value) -> update.run());
        box.setOnClickListener(v -> {
            preferences.edit().putBoolean(CHANGE_KEY, box.isChecked()).apply();
            TikTokService.dismissWakePanel();
        });
        update.run();
    }

    static boolean changesEnabled(Context context) {
        return enabled(context) && PanelFollowUp.enabled(context)
                && context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE)
                .getBoolean(CHANGE_KEY, false);
    }

    // A partial correction only mutes speech. It cannot extend the original
    // twelve-second capture window or supply a topic without a final result.
    static final class Window {
        private static final long CHANGE_MS = 2_500L;
        private final long opened;
        private long started = -1;

        Window(long now) { opened = now; }

        boolean changing() { return started >= 0; }

        long left(long now) {
            if (now < opened || changing() && now < started) return 0;
            long remaining = LIMIT_MS - (now - opened);
            if (changing()) remaining = Math.min(remaining, CHANGE_MS - (now - started));
            return Math.max(0, remaining);
        }

        boolean beginChange(long now) {
            if (changing() || left(now) == 0) return false;
            started = now;
            return true;
        }
    }

    static boolean stop(String words) { return stop(words, true); }

    static boolean stop(String words, boolean complete) {
        if (words == null || words.length() > 64) return false;
        String command = CommandParser.command(words);
        if (command.startsWith("đúng") || command.startsWith("dùng")) return false;
        String phrase = CommandParser.foldAccents(command).replaceAll(", *", " ");
        // A short interim word can still become “dừng video” or the leading
        // pause in “khoan đã, ý mình là…”. Wait for the complete phrase.
        return STOPS.contains(phrase) || complete && switch (phrase) {
            case "dung", "ngung", "thoi", "khoan da", "du roi" -> true;
            default -> false;
        };
    }

    static boolean safeAnswer(String text) {
        if (text == null || text.isBlank()) return false;
        String script = " " + CommandParser.foldAccents(text.toLowerCase(java.util.Locale.ROOT))
                .replaceAll("[^a-z]+", " ") + " ";
        for (String phrase : STOPS)
            if (script.contains(" " + phrase.replace('\'', ' ').replace('’', ' ') + " ")) return false;
        return !script.contains(" dung ") && !script.contains(" ngung ") && !script.contains(" thoi ")
                && !script.contains(" khoan da ") && !script.contains(" du roi ")
                && !script.contains(" i meant ") && !script.contains(" i mean ")
                && !script.matches(".* y (?:toi|minh|tui|to|em|anh|chi) .*");
    }

    static boolean mayBegin(boolean optedIn, boolean pending, boolean compact, boolean micBusy,
                            boolean readingPage, String script) {
        return optedIn && !pending && !compact && !micBusy && !readingPage && safeAnswer(script);
    }
}

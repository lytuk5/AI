package vn.jovi.assistant;

import android.content.Context;

/** A small, local-only question window. Never carries action or confirmation text. */
final class PanelFollowUp {
    private static final String KEY = "panel_local_questions_v1";
    static final long LIMIT_MS = 10_000L;
    static final int MAX_TURNS = 2;

    static boolean enabled(Context context) {
        return context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE)
                .getBoolean(KEY, false);
    }

    static void setEnabled(Context context, boolean enabled) {
        context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE)
                .edit().putBoolean(KEY, enabled).apply();
    }

    private int remaining;
    private boolean manual;
    private long startedAt = -1;

    void reset(boolean optIn) {
        manual = false;
        remaining = optIn ? MAX_TURNS : 0;
        startedAt = -1;
    }

    // A tap grants two local questions in this panel only. It does not grant
    // permission to listen during speech, which has its own separate opt-in.
    void requestByTap() {
        reset(true);
        manual = true;
    }

    boolean permitted(boolean stillEnabled) {
        if (!manual && !stillEnabled) reset(false);
        return manual || stillEnabled;
    }

    boolean canCorrect() { return !manual && canBegin(); }

    boolean consumeCorrection() {
        if (!canCorrect()) return false;
        remaining--;
        return true;
    }

    int currentTurn() { return active() ? MAX_TURNS - remaining : 0; }

    boolean canBegin() {
        return startedAt < 0 && remaining > 0;
    }

    static boolean mayReopen(boolean completed, boolean compact, boolean micBusy) {
        return completed && !compact && !micBusy;
    }

    boolean begin(long now) {
        if (!canBegin() || now < 0) return false;
        remaining--;
        startedAt = now;
        return true;
    }

    boolean active() { return startedAt >= 0; }

    boolean finish(long now) {
        if (!active()) return false;
        boolean inTime = now >= startedAt && now - startedAt < LIMIT_MS;
        startedAt = -1;
        if (!inTime) remaining = 0;
        return inTime;
    }

    static boolean dismisses(String text) {
        String command = CommandParser.command(text);
        if (CommandParser.isCancel(command)) return true;
        return switch (CommandParser.foldAccents(command)) {
            case "thoi bo di", "dung lai", "dung lai di", "dung nghe", "dung hoi tiep", "thoi duoc roi",
                    "thoi cam on", "xong roi", "het roi", "dong khung", "dong khung lai",
                    "dong tro ly", "tam biet", "stop listening", "dismiss", "close panel",
                    "that is all", "goodbye" -> true;
            default -> false;
        };
    }

    // A standalone thank-you can be a valid dictated reply. Extra dismissals
    // are only interpreted while listening for another local question.
    static boolean endsConversation(String text) {
        if (dismisses(text)) return true;
        return switch (CommandParser.foldAccents(CommandParser.command(text)).replaceAll(", *", " ")) {
            case "cam on nhe", "cam on nha", "cam on ban",
                    "du roi", "du roi cam on", "thoi du roi", "thoi vay nhe", "xong roi nhe",
                    "khong hoi nua", "dung nghe nua", "thoi khong hoi nua",
                    "all done", "thanks thats all", "thanks that’s all", "thanks that's all" -> true;
            default -> false;
        };
    }
}

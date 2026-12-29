package vn.jovi.assistant;

import android.content.Context;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

/** Opt-in wake audio is only for local questions and explicit app launch proposals. */
final class WakeQuery {
    // The previous option only covered questions. Do not extend existing consent.
    private static final String KEY = "local_wake_question_v2";
    private static final Pattern SENTENCE = Pattern.compile("[\\p{L} %]+[.?!]?");
    private static final Pattern SPACES = Pattern.compile(" +");

    private WakeQuery() {}

    static boolean requested(Context context) {
        return context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE).getBoolean(KEY, false);
    }

    static void setEnabled(Context context, boolean value) {
        context.getSharedPreferences("wake_settings", Context.MODE_PRIVATE).edit().putBoolean(KEY, value).apply();
    }

    static boolean enabled(Context context) {
        return requested(context) && android.os.Process.is64Bit() && VoicePack.selected(context) == VoicePack.VI
                && !WakeAlias.systemSpeechEnabled(context) && WakeService.canHearCommand(context);
    }

    static String normalize(String text) {
        if (text == null || text.length() > 160 || text.isEmpty()) return "";
        String value = Normalizer.normalize(text, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
        if (!SENTENCE.matcher(value).matches()) return "";
        return SPACES.matcher(value.replaceFirst("[.?!]$", "").trim()).replaceAll(" ");
    }

    // Preserve the read-only contract of receiveWakeTopic. This function must
    // never accept an action, a confirmation or a concatenation of commands.
    static boolean allowed(String text) {
        String sentence = normalize(text);
        if (sentence.isEmpty()) return false;
        String question = SpokenQuestions.match(CommandParser.foldAccents(sentence));
        return ShortDialogue.Topic.TIME.query.equals(question)
                || ShortDialogue.Topic.DATE.query.equals(question)
                || ShortDialogue.Topic.BATTERY.query.equals(question);
    }

    // No recorder or system provider. The wake detector supplied an endpoint,
    // so no need to wait through a second silence window while the panel is open.
    static String decode(Context context, short[] pcm, BooleanSupplier active) throws Exception {
        var speech = new VietnameseSpeech();
        CommandDecoders.Attempt attempt = null;
        try {
            if (!active.getAsBoolean() || pcm.length > 7 * VietnameseSpeech.RATE) return "";
            speech.append(pcm, pcm.length);
            speech.append(new short[2 * VietnameseSpeech.RATE], 2 * VietnameseSpeech.RATE);
            if (!speech.ended() || !active.getAsBoolean()) return "";
            attempt = new CommandDecoders.Attempt(context, speech);
            String result = attempt.result(speech, active, false, () -> {});
            if (!active.getAsBoolean()) return "";
            return allowed(result) || WakeLaunch.target(result) != null ? result : "";
        } finally {
            if (attempt != null) attempt.discard();
            speech.reset();
            Arrays.fill(pcm, (short) 0);
        }
    }
}

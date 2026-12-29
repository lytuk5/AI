package vn.jovi.assistant;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

/** Only a completed, validated phrase can open the microphone or transfer a question. */
final class WakeDetector implements AutoCloseable {
    private final Model model;
    private final WakeAlias alias;
    private final WakeAlias fallback;
    private final String grammar;
    private final String defaultGrammar;
    private final WakeAudio audio;
    private final boolean questions;
    private Recognizer configured;
    private Recognizer defaults;

    WakeDetector(Model model, WakeAlias alias, boolean questions) {
        this.model = model;
        this.alias = alias;
        this.questions = questions;
        fallback = alias.separateDefault();
        grammar = alias.grammar();
        defaultGrammar = fallback == null ? null : fallback.grammar();
        audio = new WakeAudio(questions);
    }

    private Recognizer create(String words) throws java.io.IOException {
        Recognizer decoder = new Recognizer(model, WakeAudio.RATE, words);
        try {
            decoder.setWords(true);
            decoder.setEndpointerDelays(5f, questions ? 1.1f : 0.55f, 12f);
            return decoder;
        } catch (RuntimeException | LinkageError error) {
            decoder.close();
            throw error;
        }
    }

    boolean inPhrase() { return audio.inPhrase(); }

    // Vosk timestamps remain cumulative across reset(). Give every fresh
    // segment its own decoder so a prefix offset always indexes this PCM.
    MicHandoff accept(short[] pcm, int count, VoiceRecorder mic) throws Exception {
        int size = audio.append(pcm, count);
        if (size == 0) return null;
        if (audio.discardBeforeDecode()) {
            reset();
            return null;
        }
        if (configured == null) {
            configured = create(grammar);
            if (fallback != null) defaults = create(defaultGrammar);
        }
        boolean ended = configured.acceptWaveForm(audio.block(), size);
        if (defaults != null) ended |= defaults.acceptWaveForm(audio.block(), size);
        if (!audio.ended(ended)) return null;

        try {
            if (!audio.hasSpeech()) return null;
            JSONObject primary = new JSONObject(configured.getFinalResult());
            JSONObject builtin = defaults == null ? null : new JSONObject(defaults.getFinalResult());
            if (questions) {
                double end = alias.commandStartSeconds(primary);
                if (end < 0 && builtin != null) end = fallback.commandStartSeconds(builtin);
                if (end < 0) end = retryBoundary(builtin == null ? primary : builtin);
                short[] tail = audio.questionAfter(end);
                if (tail != null) return MicHandoff.question(tail);
            }
            if (alias.detected(primary) || (builtin != null && fallback.detected(builtin))) {
                return new MicHandoff(mic);
            }
            return null;
        } finally {
            reset();
        }
    }

    private double retryBoundary(JSONObject original) throws Exception {
        double estimate = WakeAlias.retryCandidate(original);
        if (estimate < 0) return -1;
        short[] segment = audio.verificationBuffer();
        if (segment == null) return -1;
        try (Recognizer verify = create(WakeAlias.combinedGrammar())) {
            verify.acceptWaveForm(segment, audio.verificationSamples());
            var result = new JSONObject(verify.getFinalResult());
            if (!result.optString("text", "").startsWith("chô vi ơi ")) return -1;
            double verified = (fallback == null ? alias : fallback).commandStartSeconds(result);
            return WakeAlias.aligned(estimate, verified) ? verified : -1;
        }
    }

    @Override public void close() { reset(); }

    void reset() {
        audio.reset();
        if (configured != null) configured.close();
        if (defaults != null) defaults.close();
        configured = defaults = null;
    }
}

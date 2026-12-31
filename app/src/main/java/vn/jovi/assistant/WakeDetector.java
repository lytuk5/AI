package vn.jovi.assistant;

import org.json.JSONObject;
import org.vosk.Model;
import org.vosk.Recognizer;

import java.util.function.BooleanSupplier;

/** Only a completed, validated phrase can open the microphone or transfer a question. */
final class WakeDetector implements AutoCloseable {
    interface Verification {
        String check(short[] samples, int length) throws InterruptedException;
    }

    private final Verification verify;
    private final Model model;
    private final WakeAlias alias;
    private final WakeAlias fallback;
    private final String grammar;
    private final String defaultGrammar;
    private final WakeAudio audio;
    private final boolean questions;
    private final BooleanSupplier mediaActive;
    private boolean playingAtOnset;
    private String matched = "";

    String matchedPhrase() { return matched; }
    private Recognizer configured;
    private Recognizer defaults;

    WakeDetector(Model model, WakeAlias alias, boolean questions, BooleanSupplier mediaActive,
                 Verification verify) {
        this.verify = verify;
        this.model = model;
        this.alias = alias;
        this.questions = questions;
        this.mediaActive = mediaActive;
        fallback = alias.separateDefault();
        grammar = alias.grammar();
        defaultGrammar = fallback == null ? null : fallback.grammar();
        audio = new WakeAudio(questions, verify != null);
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
        matched = "";
        int size = audio.append(pcm, count);
        if (size == 0) return null;
        if (audio.discardBeforeDecode()) {
            reset();
            return null;
        }
        if (configured == null) {
            playingAtOnset = mediaActive.getAsBoolean();
            configured = create(grammar);
            if (fallback != null) defaults = create(defaultGrammar);
        }
        boolean ended = configured.acceptWaveForm(audio.block(), size);
        if (defaults != null) ended |= defaults.acceptWaveForm(audio.block(), size);
        if (!audio.ended(ended && !playingAtOnset)) return null;
        if (verify != null && !audio.ended(false) && audio.verificationSamples() <= WakeAudio.CALL_LIMIT
                && audio.callBuffer() == null && audio.hasSpeech()) return null;
        // A restricted decoder can declare an endpoint mid-sentence. During
        // playback wait for a physical pause even on the wake-only path.
        boolean playing = playingAtOnset || mediaActive.getAsBoolean();
        if (playing && !audio.ended(false)) {
            playingAtOnset = true;
            return null;
        }

        try {
            if (!audio.hasSpeech()) return null;
            int samples = audio.verificationSamples();
            JSONObject primary = new JSONObject(configured.getFinalResult());
            JSONObject builtin = defaults == null ? null : new JSONObject(defaults.getFinalResult());
            if (questions) {
                double end = alias.liveBoundary(primary, true, samples, playing);
                if (end < 0 && builtin != null) end = fallback.liveBoundary(builtin, true, samples, playing);
                if (end < 0) end = retryBoundary(alias, primary, playing);
                if (end < 0 && builtin != null) end = retryBoundary(fallback, builtin, playing);
                short[] tail = audio.questionAfter(end);
                if (tail != null) return MicHandoff.question(tail);
            }
            if (alias.liveBoundary(primary, false, samples, playing) >= 0) {
                matched = primary.optString("text");
            } else if (builtin != null && fallback.liveBoundary(builtin, false, samples, playing) >= 0) {
                matched = builtin.optString("text");
            } else if (verify != null) {
                short[] captured = audio.callBuffer();
                if (captured != null) {
                    // Never reinterpret a suffix as an action. Recheck only a
                    // short completed name, with the original playback policy.
                    if (WakeCallFilter.enhance(captured, samples)) {
                        try (Recognizer retry = create(grammar)) {
                            retry.acceptWaveForm(captured, samples);
                            var result = new JSONObject(retry.getFinalResult());
                            if (alias.liveBoundary(result, false, samples,
                                    playing || mediaActive.getAsBoolean()) >= 0) {
                                matched = result.optString("text");
                            }
                        }
                    }
                    if (matched.isEmpty() && !playing && !mediaActive.getAsBoolean()) {
                        String result = verify.check(captured, samples);
                        if (!result.isEmpty() && !mediaActive.getAsBoolean()) matched = result;
                    }
                }
            }
            return matched.isEmpty() ? null : new MicHandoff(mic);
        } finally {
            reset();
        }
    }

    private double retryBoundary(WakeAlias candidate, JSONObject original, boolean playing) throws Exception {
        double estimate = candidate.retryCandidate(original);
        if (estimate < 0) return -1;
        short[] segment = audio.verificationBuffer();
        if (segment == null) return -1;
        try (Recognizer verify = create(candidate.combinedGrammar())) {
            verify.acceptWaveForm(segment, audio.verificationSamples());
            var result = new JSONObject(verify.getFinalResult());
            if (!candidate.startsWithCall(result.optString("text", ""))) return -1;
            double verified = candidate.liveBoundary(result, true,
                    audio.verificationSamples(), playing);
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

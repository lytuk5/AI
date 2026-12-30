package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public final class WakeContextTest {
    private final WakeAlias vi = new WakeAlias("", VoicePack.VI);
    private static final String NAME = "chô vi ơi";
    private static final int TWO_SECONDS = 2 * WakeAudio.RATE;

    private static WakeAlias.Word[] words(String text, double start, double confidence) {
        String[] tokens = text.split(" ");
        var words = new WakeAlias.Word[tokens.length];
        for (int i = 0; i < tokens.length; i++) {
            words[i] = new WakeAlias.Word(tokens[i], start + i * .25, start + (i + 1) * .25, confidence);
        }
        return words;
    }

    @Test public void liveWakeMustBeginNearTheOnsetAndMatchTheCapturedSegment() {
        var normal = words(NAME, .25, .99);
        assertEquals(1, vi.liveBoundary(NAME, normal, false, TWO_SECONDS, false), 0);
        assertEquals(-1, vi.liveBoundary(NAME, normal, false, 0, false), 0);
        assertEquals(-1, vi.liveBoundary(NAME, normal, false, WakeAudio.RATE, false), 0);
        assertEquals(-1, vi.liveBoundary(NAME, normal, false, 3 * WakeAudio.RATE, false), 0);
        var conversation = words(NAME, 2.0, .99);
        assertEquals(-1, vi.liveBoundary(NAME, conversation, false, 4 * WakeAudio.RATE, false), 0);
        // The manual tester may legitimately report absolute timestamps.
        assertEquals(2.75, vi.validatedBoundary(NAME, conversation, false), 0);
    }

    @Test public void noiseBeforeAnUncertainNameRequiresStrongerEvidence() {
        var delayed = new WakeAlias.Word[] {
                new WakeAlias.Word("chô", .63, .81, .844),
                new WakeAlias.Word("vi", .811, .995, .998),
                new WakeAlias.Word("ơi", .998, 1.232, .911)
        };
        assertTrue(vi.validatedBoundary(NAME, delayed, false) > 0);
        for (boolean playing : new boolean[]{false, true}) {
            assertEquals(-1, vi.liveBoundary(NAME, delayed, false, TWO_SECONDS, playing), 0);
            assertTrue(vi.liveBoundary(NAME, words(NAME, .63, .99), false, TWO_SECONDS, playing) > 0);
        }
    }

    @Test public void playbackRejectsBorderlineNamesButKeepsClearAliasesInBothLanguages() {
        var weak = words(NAME, .25, .92);
        assertEquals(1, vi.liveBoundary(NAME, weak, false, TWO_SECONDS, false), 0);
        assertEquals(-1, vi.liveBoundary(NAME, weak, false, TWO_SECONDS, true), 0);
        var split = words(NAME, .25, 1);
        split[0] = new WakeAlias.Word("chô", .25, .5, .74);
        assertEquals(1, vi.liveBoundary(NAME, split, false, TWO_SECONDS, true), 0);
        split[0] = new WakeAlias.Word("chô", .25, .5, 1);
        split[2] = new WakeAlias.Word("ơi", .75, 1, .83);
        assertEquals(-1, vi.liveBoundary(NAME, split, false, TWO_SECONDS, true), 0);
        assertEquals(1, vi.liveBoundary(NAME, words(NAME, .25, .99), false, TWO_SECONDS, true), 0);
        var custom = new WakeAlias("Luna", VoicePack.VI);
        assertEquals(1, custom.liveBoundary("lu na ơi", words("lu na ơi", .25, .98),
                false, TWO_SECONDS, true), 0);
        var english = new WakeAlias("", VoicePack.EN);
        assertEquals(.75, english.liveBoundary("hey jovi", words("hey jovi", .25, .99),
                false, TWO_SECONDS, true), 0);
    }

    @Test public void playbackRejectsSpeechBeforeOrBetweenTheNamesSyllables() {
        var late = words(NAME, 1, .99);
        assertEquals(1.75, vi.liveBoundary(NAME, late, false, TWO_SECONDS, false), 0);
        assertEquals(-1, vi.liveBoundary(NAME, late, false, TWO_SECONDS, true), 0);
        var separated = words(NAME, .25, .99);
        separated[2] = new WakeAlias.Word("ơi", 1.25, 1.5, .99);
        assertEquals(1.5, vi.liveBoundary(NAME, separated, false, TWO_SECONDS, false), 0);
        assertEquals(-1, vi.liveBoundary(NAME, separated, false, TWO_SECONDS, true), 0);
    }

    @Test public void aCombinedRequestMustFitButItsSuffixIsNotASecondName() {
        String query = NAME + " pin còn bao nhiêu";
        var line = words(query, .25, .99);
        line[3] = new WakeAlias.Word("pin", 1, 1.25, .13);
        assertEquals(1, vi.liveBoundary(query, line, true, 3 * WakeAudio.RATE, true), 0);
        assertEquals(-1, vi.liveBoundary(query, line, false, 3 * WakeAudio.RATE, true), 0);
        assertEquals(-1, vi.liveBoundary(query, line, true, WakeAudio.RATE, false), 0);
        assertEquals(-1, vi.liveBoundary(query, words(query, 1.6, .99), true,
                5 * WakeAudio.RATE, false), 0);
    }

    @Test public void theOfflineWorkerKeepsPriorityAfterTheScreenStopsItsCommand() {
        assertFalse(BackgroundWake.commandInProgress(0, false));
        assertTrue(BackgroundWake.commandInProgress(1, false));
        assertTrue(BackgroundWake.commandInProgress(2, true));
        assertTrue(BackgroundWake.commandInProgress(0, true));
    }

    @Test public void wakeLockIsNotHeldForLostRecordersOrOtherSessions() {
        for (var input : BackgroundWake.Input.values()) {
            for (int mask = 0; mask < 16; mask++) {
                boolean available = input != BackgroundWake.Input.RETRYING && input != BackgroundWake.Input.SILENCED;
                assertEquals(available && mask == 1, BackgroundWake.holdCpu((mask & 1) != 0,
                        (mask & 2) != 0, (mask & 4) != 0, (mask & 8) != 0, input));
            }
        }
    }

    @Test public void batchingStopsWhenSpeechBeginsAndChecksConflictsMoreOften() {
        int idle = BackgroundWake.pollDelay(false, false, true);
        assertTrue(idle > BackgroundWake.pollDelay(false, false, false));
        assertTrue(idle < 300);
        assertEquals(BackgroundWake.pollDelay(true, false, false),
                BackgroundWake.pollDelay(true, false, true));
        assertTrue(BackgroundWake.pollDelay(false, true, true) > idle);
        assertTrue(BackgroundWake.silenceCheckDelay(true, false) < BackgroundWake.silenceCheckDelay(false, false));
        assertTrue(BackgroundWake.silenceCheckDelay(false, true) <= 100);
    }
}

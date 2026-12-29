package vn.jovi.assistant;

import org.junit.Test;
import java.util.Arrays;
import java.util.List;
import static org.junit.Assert.*;

public class SpeechResultPolicyTest {
    @Test public void neverRouteFollowUpsOrUnapprovedSpeechToTheSystemProvider() {
        for (boolean consent : List.of(false, true)) {
            assertEquals(VoiceInput.Engine.OFFLINE, VoiceInput.engine(false, true, consent));
            assertEquals(VoiceInput.Engine.OFFLINE, VoiceInput.engine(false, false, consent));
            assertEquals(VoiceInput.Engine.ON_DEVICE, VoiceInput.engine(true, true, consent));
        }
        assertEquals(VoiceInput.Engine.OFFLINE, VoiceInput.engine(true, false, false));
        assertEquals(VoiceInput.Engine.SYSTEM, VoiceInput.engine(true, false, true));
    }

    @Test public void conflictingResultsAreNotCommands() {
        assertNull(VoiceInput.firstPhrase(List.of("bật đèn pin", "tắt đèn pin"), new float[]{.78f, .72f}));
        assertNull(VoiceInput.firstPhrase(List.of("gọi Nam", "đừng gọi Nam"), new float[]{.81f, .75f}));
        assertFalse(OfflineVoiceInput.mayUseOpenGrammar(""));
        assertFalse(OfflineVoiceInput.mayUseOpenGrammar("đừng mở"));
    }

    @Test public void preserveProviderRankingAndDoNotGuessCommands() {
        List<String> options = List.of("đừng gọi Nam", "gọi Nam");
        assertEquals("đừng gọi Nam", VoiceInput.firstPhrase(options, new float[]{.8f, .99f}));
        assertNull(VoiceInput.firstPhrase(options, new float[]{.1f, .99f}));
        assertNull(VoiceInput.firstPhrase(List.of("confirm", "cancel"), new float[]{.2f, .9f}));
    }

    @Test public void emptyAlternativesDoNotShiftConfidence() {
        List<String> options = Arrays.asList(null, "  ", "Mở bản đồ");
        assertNull(VoiceInput.firstPhrase(options, new float[]{1f, 1f, .1f}));
        assertEquals("Mở bản đồ", VoiceInput.firstPhrase(options, new float[]{.1f, .1f, .95f}));
    }

    @Test public void normalizeVietnameseButDoNotRewriteDictation() {
        assertEquals("Tôi cần cà phê!", VoiceInput.firstPhrase(List.of("  Tôi cần cà phê!  ")));
        assertEquals("Keep   spacing", VoiceInput.firstPhrase(List.of("Keep   spacing")));
    }

    @Test public void tolerateAbsentConfidenceButRejectInvalidScores() {
        List<String> words = List.of("Yes");
        assertEquals("Yes", VoiceInput.firstPhrase(words, new float[]{}));
        assertEquals("Yes", VoiceInput.firstPhrase(words, new float[]{-1f}));
        for (float score : new float[]{Float.NaN, Float.POSITIVE_INFINITY, -.2f, 1.3f, .03f}) {
            assertNull(VoiceInput.firstPhrase(words, new float[]{score}));
        }
    }

    @Test public void preserveExplicitCancellationEvenAtLowConfidence() {
        for (String word : List.of("Hủy", "Stop!", "Jovi, hủy đi", "cancel")) {
            assertEquals(word, VoiceInput.firstPhrase(List.of(word, "yes"), new float[]{.01f, 1f}));
        }
    }

    @Test public void duplicateOrLatePreviewNeverStartsAnotherTurn() {
        var turn = new VoiceInput.Turn();
        assertTrue(turn.mayFallBack());
        assertFalse(turn.newPreview(null));
        assertTrue(turn.newPreview("mở"));
        assertFalse(turn.mayFallBack());
        assertFalse(turn.newPreview("mở"));
        assertTrue(turn.newPreview("mở bản đồ"));
        turn.ended = true;
        assertFalse(turn.newPreview("mở youtube"));
        assertNull(VoiceInput.firstPhrase(null, null));
    }

    @Test public void providerFailureOnlyRestartsBeforeListening() {
        var turn = new VoiceInput.Turn();
        turn.ready = true;
        assertFalse(turn.mayFallBack());
        turn = new VoiceInput.Turn();
        turn.ended = true;
        assertFalse(turn.mayFallBack());
        turn = new VoiceInput.Turn();
        turn.spoke = true;
        assertFalse(turn.mayFallBack());
    }
}

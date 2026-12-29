package vn.jovi.assistant;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import org.junit.Test;

import static org.junit.Assert.*;

public class CommandMicTest {
    private static final class Mic implements VoiceRecorder {
        boolean initialized = true, silenced, deny, muteOnRead, speech;
        public boolean speechSource() { return speech; }
        int starts, reads, releases;
        int[] counts = {160};
        short[] probe;
        Runnable onRead = () -> {};

        public int getState() { return initialized ? 1 : 0; }
        public int getRecordingState() { return 3; }
        public void startRecording() {
            starts++;
            if (deny) throw new SecurityException();
        }
        public int read(short[] data, int offset, int count, int mode) {
            assertEquals(0, releases);
            assertEquals(1, mode);
            probe = data;
            data[0] = 42;
            onRead.run();
            if (muteOnRead) silenced = true;
            return counts[Math.min(reads++, counts.length - 1)];
        }
        public boolean silenced() { return silenced; }
        public void stop() { fail("Not a turn yet"); }
        public void release() { assertEquals(0, releases++); }
    }

    private final Mic first = new Mic(), second = new Mic();
    private final List<Boolean> sources = new ArrayList<>();
    private final VoiceRecorder.Factory devices = (speech, bytes) -> {
        assertEquals(64000, bytes);
        sources.add(speech);
        assertTrue(sources.size() <= 2);
        if (sources.size() == 1) return first;
        assertEquals(1, first.releases);
        return second;
    };

    private VoiceRecorder start(BooleanSupplier active) throws Exception {
        return CommandMic.open(null, false, 64000, devices, active);
    }

    @Test public void workingRouteIsNotReopenedAndProbeAudioIsErased() throws Exception {
        first.counts = new int[]{0, 160};
        assertSame(first, start(() -> true));
        assertEquals(List.of(false), sources);
        assertEquals(1, first.starts);
        assertEquals(0, first.releases);
        assertEquals(2, first.reads);
        assertEquals(0, first.probe[0]);
    }

    @Test public void inheritedMicIsDrainedWithoutStartingItAgain() throws Exception {
        first.counts = new int[]{1600, 120, 0, 320};
        assertSame(first, CommandMic.open(first, false, 64000, devices, () -> true));
        assertEquals(4, first.reads);
        assertEquals(0, first.probe[0]);
        assertTrue(sources.isEmpty());
        assertEquals(0, first.starts);
        assertEquals(0, first.releases);
    }

    @Test public void cancellationDuringBacklogDrainStopsBeforeAnotherRead() throws Exception {
        AtomicBoolean active = new AtomicBoolean(true);
        first.onRead = () -> active.set(false);
        assertNull(CommandMic.open(first, false, 64000, devices, active::get));
        assertEquals(1, first.reads);
        assertEquals(1, first.releases);
        assertEquals(0, first.probe[0]);
        assertTrue(sources.isEmpty());
    }

    @Test public void muteDuringBacklogDrainCannotOpenAnAlternateRoute() {
        first.muteOnRead = true;
        assertThrows(CommandMic.Silenced.class,
                () -> CommandMic.open(first, false, 64000, devices, () -> true));
        assertTrue(sources.isEmpty());
        assertEquals(1, first.releases);
        assertEquals(0, first.probe[0]);
    }

    @Test public void disconnectedHandoffIsReleasedBeforeOpeningFreshInput() throws Exception {
        Mic stale = new Mic();
        stale.counts = new int[]{-6};
        assertSame(first, CommandMic.open(stale, false, 64000, devices, () -> true));
        assertEquals(1, stale.releases);
        assertEquals(0, stale.starts);
        assertEquals(1, first.starts);
        assertEquals(List.of(true), sources);
    }

    @Test public void recoveryUsesTheOppositeOfTheActualWakeSource() throws Exception {
        Mic stale = new Mic();
        stale.speech = true;
        stale.counts = new int[]{-6};
        assertSame(first, CommandMic.open(stale, false, 64000, devices, () -> true));
        assertEquals(List.of(false), sources);
        assertEquals(1, stale.releases);
    }

    @Test public void staleBacklogIsNeverPassedToTheDecoder() throws Exception {
        Mic stale = new Mic();
        assertSame(first, CommandMic.open(stale, false, 64000, devices, () -> true));
        assertEquals(1, stale.releases);
        assertEquals(0, stale.probe[0]);
        assertEquals(1, first.starts);
    }

    @Test public void deadObjectBeforeReadySwitchesAudioSourceOnlyOnce() throws Exception {
        first.counts = new int[]{-6};
        assertSame(second, start(() -> true));
        assertEquals(List.of(false, true), sources);
        assertEquals(1, first.releases);
        assertEquals(0, second.releases);
        assertEquals(1, second.starts);
    }

    @Test public void noDataDuringStartUsesBoundedFallback() throws Exception {
        first.counts = new int[]{0};
        assertSame(second, start(() -> true));
        assertEquals(List.of(false, true), sources);
        assertEquals(1, first.releases);
        assertTrue(first.reads <= 50);
        assertEquals(0, second.releases);
    }

    @Test public void routeFailureCannotCauseEndlessReopen() {
        first.initialized = false;
        second.counts = new int[]{-6};
        assertThrows(IllegalStateException.class,
                () -> CommandMic.open(null, true, 64000, devices, () -> true));
        assertEquals(List.of(true, false), sources);
        assertEquals(0, first.starts);
        assertEquals(1, first.releases);
        assertEquals(1, second.releases);
    }

    @Test public void platformMuteAndPermissionDenialNeverSwitchSources() {
        first.silenced = true;
        assertThrows(CommandMic.Silenced.class, () -> start(() -> true));
        assertEquals(1, first.releases);
        assertEquals(0, first.reads);
        assertEquals(List.of(false), sources);
        Mic denied = new Mic();
        denied.deny = true;
        assertThrows(SecurityException.class,
                () -> CommandMic.open(null, false, 64000, (s,b) -> denied, () -> true));
        assertEquals(1, denied.releases);
        assertEquals(1, denied.starts);
    }

    @Test public void muteAfterFirstPacketNeverPublishesReady() {
        first.muteOnRead = true;
        assertThrows(CommandMic.Silenced.class, () -> start(() -> true));
        assertEquals(0, first.probe[0]);
        assertEquals(1, first.releases);
        assertEquals(List.of(false), sources);
    }

    @Test public void cancellationDuringStartupReleasesMicAndSuppressesRetries() throws Exception {
        AtomicBoolean active = new AtomicBoolean(true);
        first.onRead = () -> active.set(false);
        assertNull(start(active::get));
        assertEquals(1, first.releases);
        assertEquals(List.of(false), sources);
        var inherited = new Mic();
        assertNull(CommandMic.open(inherited, false, 64000, devices, () -> false));
        assertEquals(1, inherited.releases);
        assertEquals(0, inherited.reads);
    }

    private static void add(VietnameseSpeech speech, int ms, int amplitude) {
        short[] frame = new short[ms * 16];
        for (int i = 0; i < frame.length; i++)
            frame[i] = (short) ((i % 2 == 0) ? amplitude : -amplitude);
        speech.append(frame, frame.length);
    }

    @Test public void quietRoomPreservesSoftSpeechAndALateCorrection() {
        var speech = new VietnameseSpeech(1950);
        add(speech, 500, 18);
        add(speech, 310, 97);
        assertTrue(speech.hasSpeech());
        add(speech, 1920, 18);
        assertFalse(speech.ended());
        assertTrue(speech.canDecode());
        int draft = speech.revision();
        add(speech, 100, 93);
        assertTrue(speech.revision() > draft);
        assertFalse(speech.canDecode());
        add(speech, 1940, 18);
        assertFalse(speech.ended());
        add(speech, 10, 18);
        assertTrue(speech.ended());
    }

    @Test public void digitalSilenceAndDitherNeverLowerTheGate() {
        var speech = new VietnameseSpeech();
        for (int noise : new int[]{0,2,4,65}) {
            speech.reset();
            add(speech, 500, noise);
            add(speech, 350, 98);
            add(speech, 2200, noise);
            assertFalse(speech.hasSpeech());
            assertFalse(speech.ended());
        }
    }

    @Test public void tighterPollingDoesNotShortenTheSelectedPause() {
        for (int ms : new int[]{1400,1700,1950,2700}) {
            var speech = new VietnameseSpeech(ms);
            add(speech, 500, 0);
            add(speech, 400, 510);
            add(speech, ms - 110, 0);
            assertEquals(20, speech.nextReadDelayMs());
            add(speech, 10, 0);
            assertTrue(speech.nextReadDelayMs() <= 10);
            add(speech, 90, 0);
            assertFalse(speech.ended());
            add(speech, 10, 0);
            assertTrue(speech.ended());
        }
    }

    @Test public void stalledAudioIsNotAnEndOfSpeechMarker() {
        assertFalse(InputContinuity.stalled(1000, 2499));
        assertTrue(InputContinuity.stalled(1000, 2500));
        assertFalse(InputContinuity.stalled(2400, 2500));
    }

    @Test public void repeatedProviderEndpointsCannotExtendTheTurnOrRunAStalePreview() {
        var turn = new VoiceInput.Turn();
        assertTrue(turn.newPreview("mở tin nhắn"));
        assertTrue(turn.end());
        assertFalse(turn.end());
        assertFalse(turn.newPreview("đồng ý"));
        assertFalse(turn.mayFallBack());
        assertTrue(VoiceInput.Turn.FINAL_RESULT_MS <= 2000);
    }
}

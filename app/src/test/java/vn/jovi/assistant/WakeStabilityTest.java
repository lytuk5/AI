package vn.jovi.assistant;

import android.media.AudioManager;

import org.junit.Test;
import java.util.Arrays;

import static org.junit.Assert.*;

public class WakeStabilityTest {
    private static short[] packet(int level) {
        short[] samples = new short[WakeAudio.MAX_READ];
        for (int i = 0; i < samples.length; i++) samples[i] = (short) (i % 2 == 0 ? level : -level);
        return samples;
    }

    @Test public void ringingAndVoiceCallsBlockWakeWithoutReadingCallDetails() {
        assertFalse(BackgroundWake.callMode(AudioManager.MODE_NORMAL));
        assertTrue(BackgroundWake.callMode(AudioManager.MODE_RINGTONE));
        assertTrue(BackgroundWake.callMode(AudioManager.MODE_IN_CALL));
        assertTrue(BackgroundWake.callMode(AudioManager.MODE_IN_COMMUNICATION));
        assertTrue(BackgroundWake.callMode(AudioManager.MODE_CALL_SCREENING));
        assertTrue(BackgroundWake.callMode(AudioManager.MODE_CALL_REDIRECT));
        assertTrue(BackgroundWake.callMode(AudioManager.MODE_COMMUNICATION_REDIRECT));
    }

    @Test public void onlyOptedInUnblockedScreenOffListeningKeepsCpuAwake() {
        for (int mask = 0; mask < 8; mask++) {
            assertEquals(mask == 1, BackgroundWake.holdCpu((mask & 1) != 0,
                    (mask & 2) != 0, (mask & 4) != 0));
        }
    }

    @Test public void unlockTransitionReservesOnlyTheCurrentTurnWithinItsOriginalDeadline() {
        assertEquals(2200L, BackgroundWake.unlockHoldUntil(1000, 30000, 7, 7));
        assertEquals(1100L, BackgroundWake.unlockHoldUntil(1000, 1100, 7, 7));
        assertEquals(0L, BackgroundWake.unlockHoldUntil(1000, 30000, 7, 8));
        assertEquals(0L, BackgroundWake.unlockHoldUntil(1000, 1000, 7, 7));
        assertEquals(0L, BackgroundWake.unlockHoldUntil(1000, 31001, 7, 7));
        assertTrue(BackgroundWake.retryUnlock(1300, 2200, 1));
        assertTrue(BackgroundWake.retryUnlock(1750, 2200, 4));
        assertFalse(BackgroundWake.retryUnlock(1900, 2200, 5));
        assertFalse(BackgroundWake.retryUnlock(2050, 2200, 1));
        assertFalse(BackgroundWake.retryUnlock(2201, 2200, 1));
    }

    @Test public void aLateBufferedPacketCannotCompleteAnInterruptedPhrase() {
        assertTrue(BackgroundWake.lostStream(-6, 2000, 2002));
        assertTrue(BackgroundWake.lostStream(0, 2000, 6000));
        assertTrue(BackgroundWake.lostStream(1600, 2000, 6000));
        assertFalse(BackgroundWake.lostStream(0, 2000, 2040));
        assertFalse(BackgroundWake.lostStream(320, 2000, 2060));
    }

    @Test public void pollingSlowsWhileIdleAndSpeedsUpForAnUtterance() {
        var audio = new WakeAudio(false);
        int idle = BackgroundWake.pollDelay(audio.inPhrase(), false);
        assertTrue(idle > 50 && idle < 100);
        assertEquals(0, audio.append(packet(130), WakeAudio.MAX_READ));
        assertTrue(BackgroundWake.pollDelay(audio.inPhrase(), false) < 50);
        assertEquals(100, BackgroundWake.pollDelay(audio.inPhrase(), true));
        audio.reset();
        assertEquals(idle, BackgroundWake.pollDelay(audio.inPhrase(), false));
    }

    @Test public void stationaryNoiseNoLongerMasksTheEndOfAQuestion() {
        for (boolean questions : new boolean[]{false, true}) {
            var audio = new WakeAudio(questions);
            short[] room = packet(345);
            short[] speech = packet(1700);
            for (int i = 0; i < 34; i++) audio.append(room, room.length);
            assertTrue(audio.ended(false));
            audio.reset();
            for (int i = 0; i < 60; i++) assertEquals(0, audio.append(room, room.length));
            assertFalse(audio.inPhrase());
            for (int i = 0; i < 36; i++) {
                audio.append(speech, speech.length);
                assertFalse(audio.ended(false));
            }
            assertTrue(audio.hasSpeech());
            assertFalse(audio.ended(false));
            for (int i = 0; i < 11; i++) audio.append(room, room.length);
            assertTrue(audio.ended(false));
            if (questions) assertNotNull(audio.questionAfter(.55));
            else assertNull(audio.questionAfter(.55));
        }
    }

    @Test public void aBriefLoudSyllableDoesNotRaiseTheNoiseGate() {
        var audio = new WakeAudio(true);
        for (int i = 0; i < 16; i++) audio.append(packet(330), WakeAudio.MAX_READ);
        for (int i = 0; i < 8; i++) audio.append(packet(240), WakeAudio.MAX_READ);
        assertFalse(audio.ended(true));
        for (int i = 0; i < 3; i++) audio.append(packet(0), WakeAudio.MAX_READ);
        assertFalse(audio.ended(true));
    }

    @Test public void tapAloneIsDiscardedBeforeAllocatingARecognizer() {
        for (boolean questions : new boolean[]{false, true}) {
            var audio = new WakeAudio(questions);
            assertEquals(0, audio.append(packet(2000), WakeAudio.MAX_READ));
            assertTrue(audio.inPhrase());
            for (int i = 0; i < 12 && !audio.ended(false); i++) {
                if (audio.append(packet(0), WakeAudio.MAX_READ) > 0)
                    assertTrue(audio.discardBeforeDecode());
            }
            assertTrue(audio.ended(false));
            assertNull(audio.verificationBuffer());
        }
    }

    @Test public void theEntireSoftOnsetSurvivesAQuietGapAfterATap() {
        var audio = new WakeAudio(false);
        short[] tap = packet(500);
        short[] rest = packet(0);
        short[] speech = packet(200);
        assertEquals(0, audio.append(tap, tap.length));
        for (int i = 0; i < 5; i++) assertEquals(0, audio.append(rest, rest.length));
        int length = audio.append(speech, speech.length);
        assertEquals(WakeAudio.RATE, length);
        assertFalse(audio.discardBeforeDecode());
        assertTrue(audio.block()[4800] > 0);
        assertTrue(audio.block()[length - speech.length] > 0);
        assertArrayEquals(new short[5 * rest.length], Arrays.copyOfRange(audio.block(),
                4800 + tap.length, length - speech.length));
    }
}

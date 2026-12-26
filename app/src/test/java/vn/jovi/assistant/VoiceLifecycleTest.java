package vn.jovi.assistant;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

public class VoiceLifecycleTest {
    @Test public void aWakePhraseIsNotAnInstruction() {
        assertTrue(WakeService.isWakePhrase("jovi jovi"));
        assertTrue(WakeService.isWakePhrase("joe vee joe vee"));
        assertFalse(WakeService.isWakePhrase("jovi"));
        assertFalse(WakeService.isWakePhrase("[unk]"));
        assertFalse(WakeService.isWakePhrase("jovi jovi open messages"));
    }

    @Test public void onlyLocalWakeMayRunWhileLockedOrAsleep() {
        assertTrue(WakeService.mayListen(true, false, false));
        assertFalse(WakeService.mayListen(true, true, false));
        assertFalse(WakeService.mayListen(false, false, false));
        assertFalse(WakeService.mayListen(false, true, false));
        assertTrue(WakeService.mayListen(false, true, true));
    }

    @Test public void unlockingLateCannotStartACommand() {
        assertTrue(WakeUnlockActivity.isFresh(1000, 31000));
        assertTrue(WakeUnlockActivity.isFresh(30999, 31000));
        assertFalse(WakeUnlockActivity.isFresh(31000, 31000));
        assertFalse(WakeUnlockActivity.isFresh(40000, 31000));
        assertFalse(WakeUnlockActivity.isFresh(100, 31000));
    }

    @Test public void emptyAlternativesDoNotHideSpeech() {
        assertEquals("Hủy", VoiceInput.firstPhrase(Arrays.asList(null, " ", "Hủy", "Gọi đi")));
        assertNull(VoiceInput.firstPhrase(Arrays.asList("", "  ", null)));
        assertNull(VoiceInput.firstPhrase(null));
    }

    @Test public void restrictedVocabularyNeverReplacesAnotherCommand() {
        assertTrue(VietnameseVoiceInput.mayUseOpenGrammar("Mở ứng dụng"));
        assertFalse(VietnameseVoiceInput.mayUseOpenGrammar("Mở Lịch"));
        assertFalse(VietnameseVoiceInput.mayUseOpenGrammar("Hủy"));
        assertFalse(VietnameseVoiceInput.mayUseOpenGrammar("Đọc tin nhắn"));
    }
}

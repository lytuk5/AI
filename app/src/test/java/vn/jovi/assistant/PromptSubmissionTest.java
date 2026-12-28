package vn.jovi.assistant;

import org.junit.Test;

import static android.view.KeyEvent.*;
import static android.view.inputmethod.EditorInfo.*;
import static org.junit.Assert.*;
import static vn.jovi.assistant.PromptSubmission.Decision.*;

public class PromptSubmissionTest {
    private final PromptSubmission prompt = new PromptSubmission();

    @Test public void onePhysicalEnterCommitsOnReleaseEvenAfterRepeats() {
        assertEquals(CONSUME, prompt.key(KEYCODE_ENTER, ACTION_DOWN, 10, 0, false));
        assertEquals(CONSUME, prompt.key(KEYCODE_ENTER, ACTION_DOWN, 10, 1, false));
        assertEquals(SUBMIT, prompt.key(KEYCODE_ENTER, ACTION_UP, 10, 0, false));
        assertEquals(CONSUME, prompt.key(KEYCODE_ENTER, ACTION_UP, 10, 0, false));
    }

    @Test public void keypadEnterAlsoRequiresItsOwnPress() {
        assertEquals(CONSUME, prompt.key(KEYCODE_ENTER, ACTION_DOWN, 10, 0, false));
        assertEquals(CONSUME, prompt.key(KEYCODE_NUMPAD_ENTER, ACTION_UP, 10, 0, false));
        assertEquals(CONSUME, prompt.key(KEYCODE_NUMPAD_ENTER, ACTION_DOWN, 11, 0, false));
        assertEquals(SUBMIT, prompt.key(KEYCODE_NUMPAD_ENTER, ACTION_UP, 11, 0, false));
    }

    @Test public void cancelledOrMismatchedPressNeverExecutesACommand() {
        prompt.key(KEYCODE_ENTER, ACTION_DOWN, 1, 0, false);
        assertEquals(CONSUME, prompt.key(KEYCODE_ENTER, ACTION_UP, 1, 0, true));
        assertEquals(CONSUME, prompt.key(KEYCODE_ENTER, ACTION_UP, 1, 0, false));
        prompt.key(KEYCODE_ENTER, ACTION_DOWN, 2, 0, false);
        assertEquals(CONSUME, prompt.key(KEYCODE_ENTER, ACTION_UP, 3, 0, false));
    }

    @Test public void losingFocusOrOpeningConfirmationCannotCarryOverEnter() {
        prompt.key(KEYCODE_ENTER, ACTION_DOWN, 1, 0, false);
        prompt.resetKey();
        assertEquals(CONSUME, prompt.key(KEYCODE_ENTER, ACTION_UP, 1, 0, false));
        var confirmation = new PromptSubmission();
        assertEquals(CONSUME, confirmation.key(KEYCODE_ENTER, ACTION_DOWN, 1, 2, false));
        assertEquals(CONSUME, confirmation.key(KEYCODE_ENTER, ACTION_UP, 1, 0, false));
        assertTrue(confirmation.claim(true, "confirm"));
    }

    @Test public void imeDoneAndKeyCallbacksCannotSubmitTwice() {
        prompt.key(KEYCODE_ENTER, ACTION_DOWN, 1, 0, false);
        assertEquals(SUBMIT, prompt.ime(IME_ACTION_DONE, IME_ACTION_DONE));
        assertTrue(prompt.claim(true, "thoi tiet tp hcm"));
        assertEquals(CONSUME, prompt.key(KEYCODE_ENTER, ACTION_UP, 1, 0, false));
        assertEquals(CONSUME, prompt.ime(IME_ACTION_DONE, IME_ACTION_DONE));
        assertFalse(prompt.claim(true, "thoi tiet tp hcm"));
    }

    @Test public void unrelatedActionsStayWithTheEditor() {
        assertEquals(PASS, prompt.key(KEYCODE_BACK, ACTION_DOWN, 1, 0, false));
        assertEquals(PASS, prompt.ime(IME_ACTION_NEXT, IME_ACTION_DONE));
        assertEquals(PASS, prompt.ime(IME_NULL, IME_ACTION_DONE));
    }

    @Test public void inactiveOrBlankInputCannotConsumeTheNextValidAnswer() {
        assertFalse(prompt.claim(false, "confirm"));
        assertFalse(prompt.claim(true, null));
        assertFalse(prompt.claim(true, " \t\n"));
        assertTrue(prompt.claim(true, "may gio roi"));
    }

    @Test public void tapAndVoiceShareOneClaimButFreshDialogCanRepeatTheSameText() {
        assertTrue(prompt.claim(true, "may gio roi"));
        assertFalse(prompt.claim(true, "may gio roi"));
        assertFalse(prompt.claim(true, "confirm"));
        assertTrue(new PromptSubmission().claim(true, "may gio roi"));
    }
}

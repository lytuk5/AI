package vn.jovi.assistant;

import android.view.KeyEvent;
import android.widget.Button;
import android.widget.EditText;

/** One per dialog, shared by the editor, button and voice callbacks on the UI thread. */
final class PromptSubmission {
    enum Decision { PASS, CONSUME, SUBMIT }

    private boolean submitted;
    private int pressedKey;
    private long pressedAt;

    boolean claim(boolean active, String phrase) {
        return phrase != null && !phrase.isBlank() && claim(active);
    }

    boolean claim(boolean active) {
        if (!active || submitted) return false;
        submitted = true;
        return true;
    }

    void resetKey() {
        pressedKey = KeyEvent.KEYCODE_UNKNOWN;
    }

    void bind(EditText editor, Button positive, int imeAction) {
        editor.setOnFocusChangeListener((v, focused) -> {
            if (!focused) resetKey();
        });
        editor.getViewTreeObserver().addOnWindowFocusChangeListener(focused -> {
            if (!focused) resetKey();
        });
        editor.setOnEditorActionListener((v, action, event) -> {
            Decision decision = event == null ? ime(action, imeAction)
                    : key(event.getKeyCode(), event.getAction(), event.getDownTime(),
                            event.getRepeatCount(), event.isCanceled());
            if (decision == Decision.PASS) return false;
            if (decision == Decision.SUBMIT && v.hasFocus() && positive.isEnabled()) positive.performClick();
            return true;
        });
    }

    Decision ime(int action, int expected) {
        if (action != expected) return Decision.PASS;
        resetKey();
        return submitted ? Decision.CONSUME : Decision.SUBMIT;
    }

    // A single-line TextView can report DONE for both halves of a physical Enter.
    // Consume the press; only a matching, uncancelled release may close the dialog.
    Decision key(int code, int action, long downTime, int repeats, boolean cancelled) {
        if (code != KeyEvent.KEYCODE_ENTER && code != KeyEvent.KEYCODE_NUMPAD_ENTER) return Decision.PASS;
        if (submitted || cancelled) {
            resetKey();
            return Decision.CONSUME;
        }
        if (action == KeyEvent.ACTION_DOWN && repeats == 0) {
            pressedKey = code;
            pressedAt = downTime;
        } else if (action == KeyEvent.ACTION_UP) {
            boolean matches = pressedKey == code && pressedAt == downTime;
            resetKey();
            if (matches) return Decision.SUBMIT;
        }
        return Decision.CONSUME;
    }
}

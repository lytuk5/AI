package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class WholeWakePhraseTest {
    @Test public void onlyRecognizesTheWholeConfiguredCall() {
        var alias = new WakeAlias("Luna", VoicePack.VI);
        for (String text : new String[]{"Lu na ơi!", "Luna ơi", "LU NA LU NA", "Luna Luna",
                "Chô vi ơi", "Jovi ơi", "Jovi Jovi"})
            assertTrue(text, alias.completeCall(WakeQuery.normalize(text)));
        for (String text : new String[]{"", "na ơi", "lu ơi", "lu na", "luna", "ơi", "chị ơi",
                "bạn ơi", "mẹ ơi", "cô vi ơi", "khi chô vi", "nova ơi", "luna ơi mở đồng hồ",
                "bạn nói luna ơi", "Luna ơi! Xóa", "Lu na ơi [unk]", "Luna ơi, mở máy"})
            assertFalse(text, alias.completeCall(WakeQuery.normalize(text)));
    }

    @Test public void noImplicitAliasOrUnconfirmedShortName() {
        assertFalse(new WakeAlias("", VoicePack.VI).completeCall("luna ơi"));
        assertFalse(new WakeAlias("Nova", VoicePack.VI).completeCall("lu na ơi"));
        assertFalse(new WakeAlias("Luna", VoicePack.EN).completeCall("luna ơi"));
        assertFalse(new WakeAlias("Mây", VoicePack.VI).completeCall("mây ơi"));
        assertFalse(new WakeAlias("", VoicePack.VI).completeCall(null));
    }
}

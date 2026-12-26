package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class CommandLookupTest {
    @Test public void onlyActiveUnlockedRequestCanDeliver() {
        assertTrue(CommandLookup.valid(true, 0, true));
        assertTrue(CommandLookup.valid(true, CommandLookup.TIMEOUT - 1, true));
        assertFalse(CommandLookup.valid(false, 1, true));
        assertFalse(CommandLookup.valid(true, 1, false));
        assertFalse(CommandLookup.valid(true, -1, true));
        assertFalse(CommandLookup.valid(true, CommandLookup.TIMEOUT, true));
        var request = new CommandLookup();
        request.cancel();
        assertFalse(request.active());
    }
}

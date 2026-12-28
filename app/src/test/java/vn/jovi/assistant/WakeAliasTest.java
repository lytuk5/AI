package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public class WakeAliasTest {
    @Test public void supportedNameNeedsAnEntirePhrase() {
        var alias = new WakeAlias(" LuNa ");
        assertTrue(alias.matches("hey luna"));
        assertTrue(alias.matches("luna luna"));
        assertTrue(alias.matches("luna oy"));
        assertTrue(alias.matches("jovi jovi"));
        assertFalse(alias.matches("luna"));
        assertFalse(alias.matches("hey luna [unk]"));
        assertFalse(alias.matches("hey luna open messages"));
        assertFalse(alias.matches("hey nova"));
        assertFalse(alias.matches("oy"));
    }

    @Test public void unknownNamesCannotChangeTheGrammar() {
        for (String name : new String[]{null, "", "luna nova", "[unk]", "a", "hey", "Lúna", "luna\" , \"go"}) {
            var alias = new WakeAlias(name);
            assertFalse(alias.matches("hey " + name));
            assertFalse(alias.matches("hey luna"));
            assertTrue(alias.matches("joe vee joe vee"));
        }
    }

    @Test public void stripsOnlyAPrefixAndPreservesTheSpokenCommand() {
        var alias = new WakeAlias("luna");
        assertEquals("Mở Zalo", alias.stripPrefix("  Luna ơi, Mở Zalo"));
        assertEquals("Mở Zalo", alias.stripPrefix("Jovi Jovi! Mở Zalo"));
        assertEquals("call Alice", alias.stripPrefix("HEY Luna, call Alice"));
        assertEquals("Hey Lunatic", alias.stripPrefix("Hey Lunatic"));
        assertEquals("Gửi Luna ơi", alias.stripPrefix("Gửi Luna ơi"));
        assertEquals("", alias.stripPrefix("Luna Luna"));
        assertEquals("Luna ơi, gọi mẹ", new WakeAlias("").stripPrefix("Luna ơi, gọi mẹ"));
    }

    @Test public void malformedOrUncertainSegmentsAreIgnored() {
        assertFalse(WakeAlias.reliable(0.79, 0.4));
        assertFalse(WakeAlias.reliable(0.95, 0.03));
        assertFalse(WakeAlias.reliable(Double.NaN, 0.42));
        assertFalse(WakeAlias.reliable(1.0, Double.NaN));
        assertTrue(WakeAlias.reliable(0.95, 0.4));
    }
}

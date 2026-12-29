package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class HomePresentationTest {
    @Test fun phoneAndSplitScreenKeepBottomNavigation() {
        assertEquals(HomeNavigation(false, true), HomeNavigation.forWindow(360f, 740f, 1f))
        assertEquals(HomeNavigation(false, false), HomeNavigation.forWindow(315f, 700f, 1f))
        assertEquals(HomeNavigation(false, false), HomeNavigation.forWindow(392f, 800f, 1.6f))
        assertFalse(HomeNavigation.forWindow(850f, 220f, 1f).rail)
    }

    @Test fun wideWindowsAllowRailAndShortWindowsUseAccessibleIcons() {
        assertEquals(HomeNavigation(true, false), HomeNavigation.forWindow(780f, 360f, 1f))
        assertEquals(HomeNavigation(true, true), HomeNavigation.forWindow(1024f, 700f, 1f))
        assertEquals(HomeNavigation(false, true), HomeNavigation.forWindow(740f, 460f, 2f))
    }

    private fun MicEnvelope.frame(ms: Long) = FloatArray(MicEnvelope.COUNT).also { read(ms, it) }

    @Test fun meterShowsNoSignalUntilItReceivesAValidLevel() {
        val meter = MicEnvelope()
        assertTrue(meter.frame(0).all { it == 0f })
        for (level in listOf(Float.NaN, Float.NEGATIVE_INFINITY, Float.POSITIVE_INFINITY, -0.5f)) {
            meter.offer(level, 12)
        }
        assertTrue(meter.frame(25).all { it == 0f })
    }

    @Test fun peakSurvivesBurstAndAgesWithTimeInsteadOfCallbackCount() {
        val meter = MicEnvelope()
        meter.offer(.25f, 0)
        repeat(48) { meter.offer(.04f, it.toLong()) }
        assertEquals(.5f, meter.frame(49)[0], .00001f)
        val frame = meter.frame(100)
        assertEquals(0f, frame[0], 0f)
        assertEquals(0f, frame[1], 0f)
        assertEquals(.5f, frame[2], .00001f)
        assertTrue(meter.frame(MicEnvelope.BIN_MS * MicEnvelope.COUNT).all { it == 0f })
    }

    @Test fun delayedCallbacksCannotReviveOldPeaksOrOverwriteANewBin() {
        val meter = MicEnvelope()
        meter.offer(5f, 0)
        assertEquals(1f, meter.frame(0)[0], 0f)
        val later = MicEnvelope.BIN_MS * MicEnvelope.COUNT
        meter.offer(.04f, later)
        meter.offer(1f, 1L)
        val frame = meter.frame(later)
        assertEquals(.2f, frame.first(), .00001f)
        assertTrue(frame.drop(1).all { it == 0f })
        assertTrue(MicEnvelope().frame(later).all { it == 0f })
    }
}

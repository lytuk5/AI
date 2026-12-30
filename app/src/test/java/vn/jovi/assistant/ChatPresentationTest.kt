package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class ChatPresentationTest {
    @Test fun phoneHasRoomForTheToolbarAndMultilineInput() {
        val pane = ChatPresentation.forPane(390f, 735f, 1f, false)
        assertTrue(pane.showHeader && pane.pinOptions && pane.showDisclaimer)
        assertFalse(pane.compact)
        assertEquals(4, pane.draftLines)
    }

    @Test fun largeTextUsesShortLabelsAndLimitsTheDraftOnSmallPhones() {
        val pane = ChatPresentation.forPane(320f, 560f, 1.8f, false)
        assertTrue(pane.compact && pane.showHeader)
        assertFalse(pane.pinOptions)
        assertFalse(pane.showDisclaimer)
        assertEquals(2, pane.draftLines)
    }

    @Test fun keyboardLeavesSpaceForSendEvenInLandscape() {
        val pane = ChatPresentation.forPane(680f, 145f, 1.3f, true)
        assertFalse(pane.showHeader || pane.pinOptions || pane.showDisclaimer)
        assertEquals(1, pane.draftLines)
        val portrait = ChatPresentation.forPane(360f, 350f, 1f, true)
        assertTrue(portrait.showHeader)
        assertFalse(portrait.pinOptions)
        assertEquals(2, portrait.draftLines)
    }

    @Test fun elapsedTimeIsRoundedDownAndDoesNotWrapAtOneHour() {
        assertEquals("0:00", elapsedLabel(-1))
        assertEquals("0:00", elapsedLabel(999))
        assertEquals("0:09", elapsedLabel(9_001))
        assertEquals("0:59", elapsedLabel(59_999))
        assertEquals("1:00", elapsedLabel(60_000))
        assertEquals("60:07", elapsedLabel(3_607_001))
    }
}

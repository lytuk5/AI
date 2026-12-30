package vn.jovi.assistant

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeVoiceActionTest {
    @Test fun micNeedsAnExplicitCurrentTapOnHomeChatOrDriving() {
        for (page in listOf(0, 1, 6)) {
            assertEquals(HomeVoiceAction.START, HomeVoiceAction.resolve("idle", page, "idle", page))
            assertEquals(HomeVoiceAction.INTERRUPT, HomeVoiceAction.resolve("speaking", page, "speaking", page))
            for (mode in listOf("preparing", "listening", "recognizing", "thinking")) {
                assertEquals(HomeVoiceAction.STOP, HomeVoiceAction.resolve(mode, page, mode, page))
            }
        }
    }

    @Test fun lateTapsAndUnrecognizedStatesCannotOpenTheMic() {
        assertEquals(HomeVoiceAction.IGNORE, HomeVoiceAction.resolve("listening", 0, "idle", 0))
        assertEquals(HomeVoiceAction.IGNORE, HomeVoiceAction.resolve("idle", 0, "speaking", 0))
        assertEquals(HomeVoiceAction.IGNORE, HomeVoiceAction.resolve("speaking", 1, "speaking", 6))
        assertEquals(HomeVoiceAction.IGNORE, HomeVoiceAction.resolve("idle", 5, "idle", 5))
        assertEquals(HomeVoiceAction.IGNORE, HomeVoiceAction.resolve("unknown", 0, "unknown", 0))
    }
}

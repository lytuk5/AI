package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class AiResourceTest {
    private val reserve = 100L * 1024 * 1024
    private val available = reserve + ModelPack.BYTES

    @Test fun coldLoadRequiresRoomForWeightsButWarmModelDoesNotCountThemTwice() {
        assertTrue(AiRuntimePolicy.canRun(false, available, reserve, cold = true))
        assertFalse(AiRuntimePolicy.canRun(false, available - 1, reserve, cold = true))
        assertTrue(AiRuntimePolicy.canRun(false, available - 1, reserve, cold = false))
        for (cold in listOf(true, false)) {
            assertFalse(AiRuntimePolicy.canRun(true, available, reserve, cold))
            assertFalse(AiRuntimePolicy.canRun(false, reserve, reserve, cold))
            assertFalse(AiRuntimePolicy.canRun(false, reserve - 1, reserve, cold))
        }
    }

    @Test fun missingSystemEstimateDoesNotDisableChatOrKeepItWarm() {
        assertTrue(AiRuntimePolicy.canRun(false, 0, 0, cold = true))
        assertFalse(AiRuntimePolicy.canRun(true, 0, 0, cold = false))
        assertEquals(0L, AiRuntimePolicy.idleMillis(false, false, 0, 0))
    }

    @Test fun privateQuestionsAndLowHeadroomAlwaysUnloadEvenInPowerSavingMode() {
        for (saving in listOf(false, true)) {
            assertEquals(0L, AiRuntimePolicy.idleMillis(false, false, available, reserve,
                powerSave = saving, cacheAllowed = false))
            assertEquals(0L, AiRuntimePolicy.idleMillis(false, true, reserve + 1, reserve, powerSave = saving))
        }
        assertEquals(5_000L, AiRuntimePolicy.idleMillis(false, false, available, reserve, powerSave = true))
    }

    @Test fun memoryChecksDoNotAccumulateOrWakeAnIdleDecoder() {
        val checks = DecoderMemoryCheck(500)
        assertFalse(checks.due(500))
        assertFalse(checks.due(2499))
        assertTrue(checks.due(2500))
        assertTrue(checks.due(10_000))
        assertFalse(checks.due(10_001))
        assertFalse(checks.due(11_999))
        assertTrue(checks.due(12_000))
    }

    @Test fun savingPowerKeepsFirstPreviewImmediateAndLimitsFurtherUiUpdates() {
        val preview = AiReplyPreview(powerSave = true)
        assertEquals("Xin", preview.next("Xin", 0))
        assertNull(preview.next("Xin chào", 100))
        assertNull(preview.next("Xin chào bạn", 249))
        assertEquals("Xin chào bạn!", preview.next("Xin chào bạn!", 250))
    }

    @Test fun unusedPromptAttemptsAreClearedWithoutDamagingTheDecoderInput() {
        val rejected = IntArray(AiPrompt.MAX_INPUT + 1) { 42 }
        val accepted = intArrayOf(11, 22, 33)
        val result = AiPrompt.tokens(listOf(AiExchange("old", "answer")), "new", true) {
            if ("old" in it) rejected else accepted
        }
        assertTrue(rejected.all { it == 0 })
        assertArrayEquals(intArrayOf(11, 22, 33), result)
        rejected.fill(12)
        assertThrows(PromptLimit::class.java) {
            AiPrompt.tokens(emptyList(), "new", true) { rejected }
        }
        assertTrue(rejected.all { it == 0 })
    }
}

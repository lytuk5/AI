package vn.jovi.assistant

import android.os.PowerManager
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AiAdaptiveTest {
    private val normal = PowerManager.THERMAL_STATUS_NONE

    @Test fun retiringBeforeDecoderStartupPreventsCachingWithoutRetiringAnotherChat() {
        val routing = AiModelSession()
        val nextChat = AiModelSession()
        routing.retire()
        routing.retire()
        val available = 2 * ModelPack.BYTES
        assertEquals(0L, AiRuntimePolicy.idleMillis(false, false, available, 1,
            cacheAllowed = !routing.retired))
        assertEquals(60_000L, AiRuntimePolicy.idleMillis(false, false, available, 1,
            cacheAllowed = !nextChat.retired))
    }

    @Test fun activityBudgetsRespectHeatMemoryAndBattery() {
        assertEquals(AiBudget.NORMAL, AiRuntimePolicy.budget(false, false, normal))
        assertEquals(AiBudget.ECONOMY, AiRuntimePolicy.budget(false, true, normal))
        assertEquals(AiBudget.LIMITED, AiRuntimePolicy.budget(true, false, normal))
        assertEquals(AiBudget.LIMITED, AiRuntimePolicy.budget(false, false, normal, 1024, 100))
        assertEquals(AiBudget.LIMITED, AiRuntimePolicy.budget(false, true, PowerManager.THERMAL_STATUS_MODERATE))
        for (budget in AiBudget.entries) {
            assertTrue(budget.contextTokens in 1..AiPrompt.MAX_INPUT)
            assertTrue(budget.outputTokens in 1..AiPrompt.MAX_OUTPUT)
            assertTrue(budget.outputTokens + AiPrompt.MAX_INPUT <= 1024)
        }
    }

    @Test fun moderateHeatDropsWarmCacheAndSevereHeatStopsAnyMode() {
        val available = 2 * ModelPack.BYTES
        for (severity in PowerManager.THERMAL_STATUS_MODERATE..PowerManager.THERMAL_STATUS_SHUTDOWN) {
            assertEquals(0L, AiRuntimePolicy.idleMillis(false, false, available, 1, thermalStatus = severity))
            if (severity >= PowerManager.THERMAL_STATUS_SEVERE) {
                for (saving in listOf(false, true)) {
                    assertThrows(ThermalLimit::class.java) { AiRuntimePolicy.budget(false, saving, severity) }
                }
            }
        }
    }

    @Test fun aRunningTurnCanOnlyReduceItsBudgetAndSlowPreviews() {
        val economy = AiBudget.NORMAL.restrictTo(AiBudget.ECONOMY)
        assertEquals(AiBudget.ECONOMY, economy.restrictTo(AiBudget.NORMAL))
        assertEquals(AiBudget.LIMITED, economy.restrictTo(AiBudget.LIMITED).restrictTo(economy))
        val ui = AiReplyPreview()
        assertEquals("A", ui.next("A", 1))
        ui.conserve()
        assertNull(ui.next("AB", 150))
        assertEquals("ABC", ui.next("ABC", 251))
    }

    @Test fun reducedContextDropsOldPairsButNeverCutsCurrentQuestion() {
        val attempts = mutableListOf<String>()
        val old = IntArray(600) { 2 }
        val query = "đ".repeat(AiPrompt.MAX_CHARS)
        val current = AiPrompt.tokens(listOf(AiExchange("first", "reply")), query, true,
            AiBudget.LIMITED.contextTokens) { text ->
            attempts.add(text)
            if ("first" in text) old else IntArray(500) { 3 }
        }
        assertEquals(2, attempts.size)
        assertTrue(attempts.all { query in it })
        assertFalse("reply" in attempts.last())
        assertTrue(old.all { it == 0 })
        assertTrue(current.all { it == 3 })
    }

    @Test fun protectedQuestionsAndAnswersNeverReachTheSpeechEngineOrDebugText() {
        val public = AiExchange("Thủ đô Việt Nam?", "**Hà Nội**.")
        assertEquals("Hà Nội.", AiPrompt.speechText(public))
        for (sensitive in listOf("Mã OTP 123456", "số hộ chiếu của tôi", "Mật **khẩu**", "my medical records")) {
            for (turn in listOf(public.copy(question = sensitive), public.copy(answer = sensitive))) {
                assertFalse(sensitive in turn.toString())
                assertNull(AiPrompt.speechText(turn))
                assertFalse(AiPrompt.record(emptyList(), turn, true).single().useAsContext)
            }
        }
    }

    @Test fun aRejectedArchiveItemDoesNotEvictAnEligibleOlderEntry() {
        val now = 2_000_000_000_000L
        val reply = "Hà Nội thuộc Việt Nam.\n\nNguồn: Hà Nội https://vi.wikipedia.org/?curid=12345678"
        val rows = (1..30).map { Turn("Hà Nội ở đâu?", reply, now - 31 + it) }
        val secret = Turn("Mã PIN 9876", reply, now)
        assertEquals(rows, ChatStore.archiveRows(rows + secret, now))
        assertEquals(30, ChatStore.recent(rows + secret, now).size)
    }

    @Test fun insufficientSpaceNeverStartsAnImportOrReplacesTheOldModel() {
        val dir = Files.createTempDirectory("jovi-ai-space").toFile()
        val target = File(dir, ModelPack.NAME)
        try {
            target.writeText("old")
            val input = byteArrayOf(42).inputStream()
            assertThrows(StorageLimit::class.java) {
                ModelPack.install(dir, input, expected = 1, active = {}, progress = { fail() },
                    freeBytes = { 32L * 1024 * 1024 })
            }
            assertEquals(1, input.available())
            assertEquals("old", target.readText())
            assertFalse(File(dir, ModelPack.NAME + ".part").exists())
        } finally {
            target.delete()
            dir.delete()
        }
    }
}

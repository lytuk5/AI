package vn.jovi.assistant

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class AiRuntimePolicyTest {
    private val earlier = AiExchange("Mèo nhà mình tên Miso", "Chào Miso!")

    private fun prompt(history: List<AiExchange>): String {
        var text = ""
        AiPrompt.tokens(history, "Kể tiếp", true) { text = it; intArrayOf(1) }
        return text
    }

    @Test fun turningContextOffThenOnNeverResurrectsOldTurns() {
        val history = listOf(earlier, AiExchange("Mèo màu gì?", "Vàng"))
        val reset = AiPrompt.forgetContext(history)
        assertEquals(history.map { it.question }, reset.map { it.question })
        assertEquals(history.map { it.answer }, reset.map { it.answer })
        assertFalse("Miso" in prompt(reset))
        assertFalse("Vàng" in prompt(reset))
        val next = AiPrompt.record(reset, AiExchange("Chó tên Kiki", "Chào Kiki"), true)
        assertTrue("Kiki" in prompt(next))
        assertFalse("Miso" in prompt(next))
    }

    @Test fun protectedQuestionAndReplyAreNeverForwardedToLaterPrompts() {
        for (text in listOf("Mã OTP 123456", "Mật khẩu của tôi", "Contact user@example.com", "My PIN is 4123")) {
            assertFalse(AiPrompt.contextAllowed(text))
            for (exchange in listOf(AiExchange(text, "Đã hiểu"), AiExchange("Câu trả lời", text))) {
                val history = AiPrompt.record(listOf(earlier), exchange, true)
                assertFalse(history.last().useAsContext)
                assertFalse(text in prompt(history))
                assertFalse("Miso" in prompt(history))
            }
        }
    }

    @Test fun standaloneAndSystemResponsesAreBoundaries() {
        val reply = AiExchange("Viết một đoạn", "Cây xanh")
        val standalone = AiPrompt.record(listOf(earlier), reply, false)
        val notice = AiPrompt.record(listOf(earlier), reply.copy(useAsContext = false), true)
        for (history in listOf(standalone, notice)) {
            assertFalse("Cây xanh" in prompt(history))
            assertFalse("Miso" in prompt(history))
        }
    }

    @Test fun displayStillKeepsTwentyTurnsAndModelAtMostFour() {
        var history = emptyList<AiExchange>()
        for (i in 1..25) history = AiPrompt.record(history, AiExchange("turn $i", "reply $i"), true)
        assertEquals(20, history.size)
        assertEquals("turn 6", history.first().question)
        val prompt = prompt(history)
        assertFalse("turn 21" in prompt)
        assertTrue("turn 22" in prompt && "reply 25" in prompt)
    }

    @Test fun lowMemoryNeverKeepsModelWarm() {
        val plenty = 2 * ModelPack.BYTES
        assertEquals(0L, AiRuntimePolicy.idleMillis(true, false, plenty, 1))
        assertEquals(0L, AiRuntimePolicy.idleMillis(false, false, 100, 100))
        assertEquals(0L, AiRuntimePolicy.idleMillis(false, false, 90, 100))
    }

    @Test fun warmWindowIsShortOnLowRamOrLimitedHeadroom() {
        val available = ModelPack.BYTES + 100
        assertEquals(10_000L, AiRuntimePolicy.idleMillis(false, true, available, 100))
        assertEquals(10_000L, AiRuntimePolicy.idleMillis(false, false, available - 1, 100))
        assertEquals(60_000L, AiRuntimePolicy.idleMillis(false, false, available, 100))
    }

    @Test fun firstReadablePreviewIsImmediateAndRapidUpdatesAreCoalesced() {
        val preview = AiReplyPreview()
        val text = StringBuilder("\u0000 ")
        assertNull(preview.next(text, 0))
        assertEquals("Xin", preview.next(text.append("Xin"), 1))
        assertNull(preview.next(text.append(" chào"), 100))
        assertEquals("Xin chào bạn", preview.next(text.append(" bạn"), 101))
        assertNull(preview.next(text, 201))
        assertEquals("Xin chào bạn!", preview.next(text.append("!"), 301))
    }

    @Test fun repeatedSuffixScansMutableDecoderBuffer() {
        val phrase = "Đây là phần lặp lại. "
        val text = StringBuilder("Chào bạn. ").append(phrase.repeat(3))
        assertEquals(phrase.length, AiPrompt.repeatedSuffix(text))
        assertEquals(0, AiPrompt.repeatedSuffix(text.append(" khác")))
    }

    @Test fun assistantIdentityDoesNotRequireTheModelOrExposeProfileDataInPrompt() {
        for (question in listOf("Mây ơi, bạn tên gì?", "Mây, tên bạn là gì?", "Xin chào Mây!", "Ban la ai?")) {
            assertTrue(question, AiPrompt.capabilityReply(question, true, "Mây")?.contains("Mây") == true)
        }
        assertTrue(AiPrompt.capabilityReply("Hey Nova, what's your name?", false, "Nova")!!.contains("Nova"))
        assertTrue(AiPrompt.capabilityReply("Mây ơi, bật đèn pin", true, "Mây")!!.contains("Mây chưa thực hiện"))
        assertNull(AiPrompt.capabilityReply("Mây có màu gì?", true, "Mây"))
        assertNull(AiPrompt.capabilityReply("Dịch câu bạn tên là gì", true, "Mây"))
        assertFalse("Mây" in prompt(emptyList()))
    }

    @Test fun cancelledDecoderCannotPublishLateTextToAnotherTurn() = runBlocking {
        withTimeout(5_000) {
            var oldUpdate: ((String) -> Unit)? = null
            val shown = mutableListOf<String>()
            val firstVisible = CompletableDeferred<Unit>()
            val old = launch {
                streamReply({ shown.add(it); firstVisible.complete(Unit) }) { update ->
                    oldUpdate = update
                    update("first")
                    awaitCancellation()
                }
            }
            firstVisible.await()
            old.cancelAndJoin()
            oldUpdate!!.invoke("late")
            val next = streamReply({ shown.add(it) }) { AiExchange("second", "complete") }
            assertEquals("complete", next.answer)
            assertEquals(listOf("first"), shown)
        }
    }

    @Test fun failureReachesCallerWithoutLeavingACollectorRunning() = runBlocking {
        withTimeout(5_000) {
            try {
                streamReply({}) { throw EmptyReply() }
                fail("missing decoder error")
            } catch (_: EmptyReply) {
                // The failed turn must finish without waiting for another preview.
            }
        }
    }

    @Test fun aLocalCalculationSkipsItsTextButRespectsAllPrivacyBoundaries() {
        val prior = listOf(earlier)
        val math = AiExchange("125 × 8", "125 × 8 = 1000")
        val next = AiPrompt.recordCalculation(prior, math, true)
        assertTrue("Miso" in prompt(next))
        assertFalse("125" in prompt(next) || "1000" in prompt(next))
        assertEquals(math.answer, next.last().answer)
        for (history in listOf(AiPrompt.forgetContext(next),
                AiPrompt.recordCalculation(prior, math, false),
                AiPrompt.recordCalculation(prior, math.copy(question = "OTP 123456"), true),
                AiPrompt.recordCalculation(prior, math.copy(answer = "My PIN is 4123"), true),
                AiPrompt.recordCalculation(AiPrompt.record(prior, AiExchange("Mở Zalo","Go home"), false), math, true))) {
            assertFalse("Miso" in prompt(AiPrompt.recordCalculation(history, math, true)))
        }
    }
}

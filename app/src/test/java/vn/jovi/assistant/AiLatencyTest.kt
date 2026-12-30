package vn.jovi.assistant

import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class AiLatencyTest {
    @Test fun shortPromptUsesOneNativeCallWithoutCopying() {
        val input = intArrayOf(1, 2, 3)
        var calls = 0
        appendPrompt(input, { AiBudget.LIMITED }) {
            assertSame(input, it)
            calls++
        }
        assertEquals(1, calls)
        assertArrayEquals(intArrayOf(1, 2, 3), input)
    }

    @Test fun longPromptsRespectChangingResourcesAndEraseTemporaryArrays() {
        val input = IntArray(AiPrompt.MAX_INPUT) { it + 1 }
        val chunks = mutableListOf<IntArray>()
        val received = mutableListOf<Int>()
        appendPrompt(input, {
            when (chunks.size) {
                0 -> AiBudget.NORMAL
                1 -> AiBudget.ECONOMY
                else -> AiBudget.LIMITED
            }
        }) {
            chunks += it
            received += it.toList()
        }
        assertEquals(input.toList(), received)
        assertEquals(192, chunks[0].size)
        assertEquals(96, chunks[1].size)
        assertTrue(chunks.drop(2).all { it.size in 1..64 })
        assertTrue(chunks.all { part -> part.all { it == 0 } })
    }

    @Test fun cancelOrTrimStopsBeforeTheNextNativeCall() {
        for (cancel in listOf(false, true)) {
            val session = AiModelSession()
            var calls = 0
            val failure = runCatching {
                appendPrompt(IntArray(600), {
                    if (calls > 0 && cancel) throw CancellationException()
                    session.ensureAvailable()
                    AiBudget.NORMAL
                }) {
                    calls++
                    session.retire()
                }
            }.exceptionOrNull()
            assertTrue(if (cancel) failure is CancellationException else failure is MemoryLimit)
            assertEquals(1, calls)
        }
    }

    @Test fun failureDuringPrefillClearsBorrowedSlice() {
        var slice: IntArray? = null
        assertThrows(IllegalStateException::class.java) {
            appendPrompt(IntArray(600) { 42 }, { AiBudget.LIMITED }) {
                slice = it
                error("synthetic failure")
            }
        }
        assertTrue(requireNotNull(slice).all { it == 0 })
    }

    @Test fun openingFormattingCannotDelayFirstReadableWordOrRepeatIt() {
        val preview = AiReplyPreview(powerSave = true)
        assertNull(preview.next("**", 0))
        assertEquals("**Xin", preview.next("**Xin", 1))
        assertNull(preview.next("**Xin\u0000", 260))
        assertEquals("**Xin chào", preview.next("**Xin\u0000 chào", 261))
        assertEquals("42", AiReplyPreview().next("42", 0))
        assertEquals("👍", AiReplyPreview().next("👍", 0))
    }

    @Test fun largeWeightsStayWarmForLessTimeWhenMemoryIsTight() {
        val free = 1_700L * 1024 * 1024
        assertEquals(60_000L, AiRuntimePolicy.idleMillis(false, false, free, 0, profile = QwenProfile.SMALL))
        assertEquals(10_000L, AiRuntimePolicy.idleMillis(false, false, free, 0, profile = QwenProfile.LARGE))
        assertEquals(0L, AiRuntimePolicy.idleMillis(false, false, free, 0,
            cacheAllowed = false, profile = QwenProfile.LARGE))
    }

    private fun frame(role: Int, content: Int) = intArrayOf(151644, role, 198, content, 151645, 198)
    private val system = frame(8948, 1)
    private val newest = frame(872, 2) + frame(77091, 3)
    private val question = frame(872, 4) + intArrayOf(151644, 77091, 198, 151667, 271, 151668, 271)
    private val history = (1..4).map { AiExchange("query $it", "reply $it") }

    @Test fun longConversationNeedsOnlyOneEncodingAndKeepsWholePairs() {
        val all = system + frame(872, 50) + frame(77091, 51) + frame(872, 52) + frame(77091, 53) +
            frame(872, 54) + frame(77091, 55) + newest + question
        val expected = system + newest + question
        var calls = 0
        val result = AiPrompt.tokens(history, "continue", false, expected.size) { calls++; all }
        assertEquals(1, calls)
        assertArrayEquals(expected, result)
        assertTrue(all.all { it == 0 })
    }

    @Test fun compactingNeverTruncatesTheQuestionOrIgnoresHardLimit() {
        val old = system + newest + question
        val ids = AiPrompt.tokens(history.take(1), "continue", false, 1) { old }
        assertArrayEquals(system + question, ids)
        assertTrue(old.all { it == 0 })
        val huge = system + newest + question + IntArray(AiPrompt.MAX_INPUT) { 16 }
        assertThrows(PromptLimit::class.java) {
            AiPrompt.tokens(history.take(1), "continue", false) { huge }
        }
        assertTrue(huge.all { it == 0 })
    }

    @Test fun unknownTokenizerLayoutFallsBackToFullTextEncoding() {
        val wrong = system + frame(8948, 12) + frame(77091, 13) + question
        val remaining = system + question
        val ids = AiPrompt.tokens(history.take(1), "continue", false, remaining.size) {
            if ("query 1" in it) wrong else remaining
        }
        assertSame(remaining, ids)
        assertTrue(wrong.all { it == 0 })
    }

    @Test fun groundedFollowUpIncludesOnlyOneVerifiedPassage() {
        val source = requireNotNull(OfflineKnowledge.answer("Thủ đô của Việt Nam là gì?", true))
        val prior = AiExchange("Giải thích thêm", "AI commentary", reference = source)
        AiPrompt.tokens(history + prior, "Giải thích thêm", true) { text ->
            assertTrue(source in text)
            assertEquals(text.indexOf(source), text.lastIndexOf(source))
            assertFalse("AI commentary" in text || "query 4" in text)
            assertTrue("<|im_start|>user\nGiải thích thêm" in text)
            intArrayOf(1)
        }
    }
}

package vn.jovi.assistant

import java.io.File
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class AiChatReviewTest {
    @org.junit.Test fun trimOnlyAccidentalDuplicatePeriod() {
        org.junit.Assert.assertEquals("Hà Nội.", AiPrompt.complete(" Hà Nội.. "))
        org.junit.Assert.assertEquals("Chờ...", AiPrompt.complete("Chờ..."))
        org.junit.Assert.assertEquals("../..", AiPrompt.complete("../.."))
    }

    @Test fun standaloneQuestionCutsOffEarlierContext() {
        val history = listOf(
            AiExchange("secret1", "secret2"),
            AiExchange("private3", "private4", useAsContext = false),
            AiExchange("recent5", "recent6")
        )
        AiPrompt.tokens(history, "question", true) {
            assertFalse(it.contains("secret") || it.contains("private"))
            assertTrue(it.contains("recent5") && it.contains("recent6"))
            intArrayOf(0)
        }
    }

    @Test fun localActionRequestsAreExplainedWithoutPromisingExecution() {
        for (request in listOf("Gọi điện cho mẹ", "Hãy gửi tin nhắn cho bạn", "Jovi, bật đèn pin")) {
            assertTrue(AiPrompt.capabilityReply(request, true)!!.contains("chưa thực hiện"))
        }
        assertTrue(AiPrompt.capabilityReply("Please call Mom", false)!!.contains("No action"))
        assertNull(AiPrompt.capabilityReply("Cách gọi điện bằng Android?", true))
        assertNull(AiPrompt.capabilityReply("Gọi tên các tỉnh miền Trung", true))
    }

    @Test fun noInventedWeatherInOfflineChat() {
        for (request in listOf("Hôm nay Hà Nội có mưa không?", "Thời tiết Huế ngày mai", "Weather today?")) {
            assertNotNull(AiPrompt.capabilityReply(request, true))
        }
        assertNull(AiPrompt.capabilityReply("Thời tiết khác khí hậu như thế nào?", true))
        assertNull(AiPrompt.capabilityReply("Translate the weather today", false))
    }

    @Test fun rejectsOnlyControlOrTemplateContent() {
        for (input in listOf("\u0000", "\u001f \u202e", "<think> </think>", "<tool_call>")) {
            assertFalse(AiPrompt.hasQuestion(input))
            assertThrows(PromptLimit::class.java) { AiPrompt.tokens(emptyList(), input, true) { intArrayOf(1) } }
        }
        assertTrue(AiPrompt.hasQuestion("Vì sao 2 < 3?"))
        assertEquals("Hi\nJovi", AiPrompt.visible("\u202eHi\n\u0000Jovi"))
    }

    @Test fun neverDecodeQwenControlsOrPadding() {
        assertFalse(AiPrompt.isControlToken(151642))
        for (token in 151643 until 151936) assertTrue(AiPrompt.isControlToken(token))
        assertTrue(AiPrompt.isControlToken(-1))
        assertTrue(AiPrompt.isEndToken(151645) && AiPrompt.isEndToken(151643))
        assertFalse(AiPrompt.isEndToken(151657))
    }

    @Test fun repeatedAnswerCanBeCutToOneCopy() {
        val phrase = "Vui lòng kiểm tra lại. "
        val text = "Bạn nhé. " + phrase.repeat(3)
        assertEquals("Bạn nhé. " + phrase, text.dropLast(2 * AiPrompt.repeatedSuffix(text)))
    }

    @Test fun cachedModelChecksBytesEvenAtTheRightLength() {
        val file = File.createTempFile("jovi-qwen-check", ".tmp")
        try {
            val expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
            file.writeText("abc")
            assertTrue(ModelIntegrity.matches(file, 3L, expected, ByteArray(2)) {})
            file.writeText("abd")
            assertFalse(ModelIntegrity.matches(file, 3L, expected, ByteArray(2)) {})
            assertFalse(ModelIntegrity.matches(file, 4L, expected, ByteArray(2)) {})
            assertThrows(CancellationException::class.java) {
                ModelIntegrity.matches(file, 3L, expected, ByteArray(2)) { throw CancellationException() }
            }
        } finally {
            file.delete()
        }
    }
}

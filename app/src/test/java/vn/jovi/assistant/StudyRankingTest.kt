package vn.jovi.assistant

import org.junit.Test
import org.junit.Assert.*

class StudyRankingTest {
    @Test fun keepsBestThreeWithStableTies() {
        val source = "Mars one.\nMars two.\nMars three.\nMars orbit four.\nMars five."
        assertEquals("“Mars orbit four.”\n\n“Mars one.”\n\n“Mars two.”",
            StudyText.answer(source, "Mars orbit"))
        assertEquals("", StudyText.answer(source, "Venus"))
    }
    @Test fun handlesLargeRepeatedInput() {
        val doc = "Hà Nội là thủ đô của Việt Nam.\n".repeat(1800)
        assertEquals("• Hà Nội là thủ đô của Việt Nam.", StudyText.summary(doc))
        assertEquals("“Hà Nội là thủ đô của Việt Nam.”", StudyText.answer(doc, "Việt Nam"))
    }
    @Test fun handlesUnicodeChunkBoundary() {
        assertEquals(listOf("ab", "🌱", "cd"), StudyText.chunks("ab🌱cd", 2))
    }

    @Test fun stableTopFourWithLateHighScore() {
        val lines = listOf("Alpha", "Beta", "Gamma", "Delta", "Epsilon", "Venus Mars Neptune Saturn")
        org.junit.Assert.assertEquals("• Alpha\n\n• Beta\n\n• Gamma\n\n• Venus Mars Neptune Saturn",
            StudyText.summary(lines.joinToString("\n")))
    }

    @Test fun vietnameseStopWordsWithCombiningAccents() {
        val q = java.text.Normalizer.normalize("là gì", java.text.Normalizer.Form.NFD)
        org.junit.Assert.assertEquals("", StudyText.answer("Hà Nội là thủ đô.", q))
    }

    @Test fun interruptionStopsLongDocuments() {
        Thread.currentThread().interrupt()
        try {
            StudyText.summary("Alpha\n".repeat(8000))
            org.junit.Assert.fail("Expected interruption")
        } catch (_: InterruptedException) {
            org.junit.Assert.assertTrue(Thread.currentThread().isInterrupted)
        } finally {
            Thread.interrupted()
        }
    }
}

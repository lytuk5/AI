package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class StudyTextTest {
    private val doc = "Hà Nội là thủ đô của Việt Nam.\nParis is the capital of France."
    @Test fun extractsOnlyMatchingEvidence() {
        assertEquals("“Hà Nội là thủ đô của Việt Nam.”", StudyText.answer(doc, "Thu do Viet Nam?"))
        assertEquals("“Paris is the capital of France.”", StudyText.answer(doc, "What is the capital of France?"))
        assertEquals("", StudyText.answer(doc, "What is Jupiter?"))
        assertEquals("", StudyText.answer(doc, "là gì?"))
    }
    @Test fun reviewAndSummary() {
        val quiz = StudyText.quiz(doc)
        assertEquals(2, quiz.size)
        quiz.forEach { (q, a) -> assertTrue(doc.contains(q.replace("____", a))) }
        assertEquals(StudyText.summary(doc), StudyText.summary(doc + "\n" + doc))
        assertTrue(StudyText.quiz("").isEmpty())
    }
    @Test fun keepsSurrogatePairs() {
        val text = "abc😀def😀"
        val pieces = StudyText.chunks(text, 4)
        assertTrue(pieces.all { it.length <= 4 && !it.last().isHighSurrogate() })
        assertEquals(text, pieces.joinToString(""))
    }
}

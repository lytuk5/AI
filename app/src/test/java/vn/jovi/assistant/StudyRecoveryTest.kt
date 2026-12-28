package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class StudyRecoveryTest {
    private val old = StudyState(StudySource("Mars has two moons."), R.string.study_ready,
        title = R.string.study_quiz, result = "Mars has ____ moons.", answers = "two")

    @Test fun blankReplacementKeepsQuiz() {
        val next = old.withDocument(StudySource(" \n\t"))
        assertEquals(old.copy(status = R.string.study_empty), next)
        assertSame(old.source, next.source)
    }
    @Test fun failedImportKeepsAnswersAndClearsBusyFlag() {
        for (reason in listOf(R.string.study_failed, R.string.study_large, R.string.study_camera_error)) {
            val failed = old.copy(busy = true).recover(reason)
            assertEquals(old.copy(status = reason), failed)
        }
    }
    @Test fun nextSuccessDropsOldAnswers() {
        val source = StudySource("Saturn has rings.")
        assertEquals(StudyState(source), old.withDocument(source))
    }
    @Test fun firstPhotoWithoutTextStillShowsLabels() {
        val photo = StudySource("", labels = "Lake")
        assertEquals(photo, StudyState().withDocument(photo).source)
    }
    @Test fun vietnameseWindowsAndUtf8Exports() {
        val text = "Học tiếng Việt và tiếng Anh 🐳"
        for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE))
            assertEquals(text, StudyReader.decodeText(("\uFEFF" + text).toByteArray(charset)).text)
        assertEquals(text, StudyReader.decodeText(text.toByteArray()).text)
    }
    @Test fun brokenEncodingFailsWithoutReplacementCharacters() {
        for (bytes in listOf(byteArrayOf(-1,-2,65),byteArrayOf(-61),byteArrayOf(65,0,66)))
            assertTrue(runCatching { StudyReader.decodeText(bytes) }.isFailure)
    }
    @Test fun cappedTextDoesNotSplitEmoji() {
        val prefix = "x".repeat(StudyText.LIMIT - 1)
        val doc = StudyReader.decodeText((prefix + "🐳" + "y".repeat(4)).toByteArray())
        assertTrue(doc.truncated)
        assertEquals(prefix, doc.text)
    }

    @Test fun emptyTextFileDoesNotDiscardLabels() {
        val prior = StudyState(StudySource("", labels = "Beach"))
        val empty = prior.withDocument(StudySource(""))
        assertEquals("Beach", empty.source.labels)
        assertEquals(R.string.study_empty, empty.status)
        assertEquals("Lake", empty.withDocument(StudySource("", labels = "Lake")).source.labels)
    }
}

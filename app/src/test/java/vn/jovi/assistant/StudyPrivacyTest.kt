package vn.jovi.assistant

import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StudyPrivacyTest {
    @get:Rule val cache = TemporaryFolder()

    @Test fun scanNeedsFreshApprovalEvenAfterPreviousApproval() {
        for (raw in listOf("image/jpeg", " IMAGE/PNG ; charset=utf-8", "APPLICATION/PDF", "image/*")) {
            val request = assertThrows(StudyScanRequired::class.java) { StudyReader.checkedType(raw) }
            assertEquals(raw.substringBefore(';').trim().lowercase(), request.mime)
            assertEquals(request.mime, StudyReader.checkedType(request.mime, approvedScan = true))
            assertThrows(StudyScanRequired::class.java) { StudyReader.checkedType(request.mime) }
        }
    }

    @Test fun plainAndOfficeTypesDoNotRequestMlKit() {
        for (type in listOf("text/plain", "text/csv", "text/markdown", StudyReader.DOCX, StudyReader.PPTX)) {
            assertEquals(type, StudyReader.checkedType(type))
        }
    }

    @Test fun approvalCannotEnableUnsupportedFileTypes() {
        for (type in listOf(null, "", "text/html", "application/zip", "image/", "file/pdf")) {
            assertThrows(IllegalArgumentException::class.java) { StudyReader.checkedType(type, true) }
        }
    }

    @Test fun inlineSharesUseTheSameTableRulesAsFiles() {
        val csv = "Họ tên,Điểm\nHà,9"
        assertEquals("Dòng 1 · Họ tên: Hà | Điểm: 9", StudyReader.sharedText(csv, "text/csv", true).text)
        assertEquals(csv, StudyReader.sharedText(csv, "text/plain", true).text)
        assertThrows(IllegalArgumentException::class.java) { StudyReader.sharedText("abc\u0000", "text/plain", false) }
        assertThrows(IllegalArgumentException::class.java) { StudyReader.sharedText(csv, "image/jpeg", true) }
    }

    @Test fun cancelledShareDoesNotParseText() {
        Thread.currentThread().interrupt()
        try {
            assertThrows(InterruptedException::class.java) { StudyReader.sharedText("Test", "text/plain", false) }
        } finally {
            Thread.interrupted()
        }
    }

    @Test fun cleanupOnlyTouchesOldOwnedFiles() {
        val now = System.currentTimeMillis()
        val old = now - TimeUnit.DAYS.toMillis(2)
        val dir = cache.newFolder("study_camera")
        val stale = cache.newFile("study-123.tmp")
        val photo = dir.resolve("photo-456.jpg").apply { createNewFile() }
        val pending = dir.resolve("photo-789.jpg").apply { createNewFile() }
        val unrelated = cache.newFile("study-user.tmp")
        val unrelatedPhoto = dir.resolve("original.jpg").apply { createNewFile() }
        val recent = cache.newFile("study-987.tmp")
        listOf(stale, photo, pending, unrelated, unrelatedPhoto).forEach { assertTrue(it.setLastModified(old)) }
        StudyReader.cleanOldCopies(cache.root, now, pending)
        assertFalse(stale.exists())
        assertFalse(photo.exists())
        listOf(pending, unrelated, unrelatedPhoto, recent).forEach { assertTrue(it.exists()) }
    }

    @Test fun intactVietnamesePhraseOutranksScatteredKeywords() {
        val doc = "Học sâu về máy ảnh.\nHọc máy là một ngành nghiên cứu."
        assertTrue(StudyText.answer(doc, "hoc may").startsWith("“Học máy là một ngành nghiên cứu.”"))
    }

    @Test fun exactMatchesRespectWordBoundaries() {
        val doc = "Mars has an orbit.\nMars orbital maps track orbit."
        assertTrue(StudyText.answer(doc, "Mars orbit").startsWith("“Mars has an orbit.”"))
    }
}

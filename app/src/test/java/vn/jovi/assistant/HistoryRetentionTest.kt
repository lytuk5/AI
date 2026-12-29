package vn.jovi.assistant

import org.junit.Test
import org.junit.Assert.*

class HistoryRetentionTest {
    private val now = 2000000000000L
    @Test fun expiresOldItemsAndKeepsTheBoundary() {
        val cutoff = now - 7L * 24 * 3600000
        val keep = Turn("Paris", "France", cutoff, "Nova")
        assertEquals(listOf(keep), ChatStore.recent(listOf(keep.copy(time=cutoff-1), keep), now))
    }
    @Test fun deletingAnAnswerSurvivesAnAssistantRenameAndReload() {
        val original = Turn("Question", "Reply", now, "Aurora")
        val repeat = original.copy(time = now + 1)
        val stored = Turn(original.question, original.answer, original.time)
        assertEquals(listOf(repeat), ChatStore.without(listOf(stored, repeat), original))
        assertEquals(listOf(repeat), ChatStore.without(listOf(original, repeat), stored))
    }
    @Test fun capsHistoryWithoutReordering() {
        val rows = (0..40).map { Turn("Item $it", "Answer", now - 41 + it, "Nova") }
        assertEquals(rows.drop(11), ChatStore.recent(rows, now))
        assertEquals("Nova", rows.first().speaker)
    }

    @Test fun archiveRechecksLegacyRowsAndKeepsThePublicOnes() {
        val source = "\n\nNguồn: Hà Nội https://vi.wikipedia.org/?curid=12345678"
        val row = Turn("Hà Nội ở đâu?", "Hà Nội thuộc Việt Nam.$source", now - 1)
        val next = row.copy(time = now)
        val legacy = listOf(row, row.copy(question = "Mã mở khóa là gì?"),
            row.copy(answer = "Backup code$source"), row.copy(answer = "Không có kết quả"),
            row.copy(time = now + 1), next)
        assertEquals(listOf(row, next), ChatStore.archiveRows(legacy, now))
    }
}

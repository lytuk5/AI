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
}

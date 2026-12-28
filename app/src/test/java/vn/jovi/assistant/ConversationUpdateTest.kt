package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class ConversationUpdateTest {
    @Test fun writingUpdatesCloseOnlyMatchingWork() {
        val result = ConversationDigest.summarize("""
            Mai: Mình sẽ viết báo cáo.
            An: Mình sẽ viết báo cáo.
            Mai: Mình vừa viết xong báo cáo.
        """.trimIndent())
        assertEquals(listOf("Mai: Mình vừa viết xong báo cáo."), result.highlights)
        assertEquals(listOf("An: Mình sẽ viết báo cáo."), result.followUps)
    }

    @Test fun supportsWritingInEnglishAndKeepsOtherObjects() {
        val result = ConversationDigest.summarize("""
            Sue: I will write the report.
            Sue: I will write the letter.
            Sue: I wrote the report.
        """.trimIndent())
        assertEquals(listOf("Sue: I wrote the report."), result.highlights)
        assertEquals(listOf("Sue: I will write the letter."), result.followUps)
    }

    @Test fun preserveFutureOrNegatedTasks() {
        val task = "Minh: Mình sẽ viết báo cáo."
        val digest = ConversationDigest.summarize("$task\nMinh: Mình chưa viết xong báo cáo.")
        assertEquals(listOf(task), digest.followUps)
    }

    @Test fun credentialRepliesSkipBlankLinesAndStayOutOfSummary() {
        val digest = ConversationDigest.summarize(
            "An: API key is…\n\nAn: SecretExample\nLan: Mã xác minh là…\nLan: BlueExample\nAn: Hẹn lúc 13:40.")
        assertEquals(listOf("An: Hẹn lúc 13:40."), digest.highlights)
        assertTrue(digest.followUps.isEmpty())
        assertTrue(digest.questions.isEmpty())
        assertTrue(digest.filtered)
        assertFalse(digest.toString().contains("13:40"))
    }
}

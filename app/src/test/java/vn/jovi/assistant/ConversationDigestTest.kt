package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class ConversationDigestTest {
    @Test fun groupsSpeakerTurnsWithoutInventingNamesOrTimes() {
        val digest = ConversationDigest.summarize("""
            Lan: Chào mọi người!
            An: Chốt lịch họp lúc 14:30 thứ sáu.
            Vy: Mình sẽ gửi báo cáo trước 12h.
            An: Ai phụ trách phần demo?
            Lan: OK.
        """.trimIndent())
        assertEquals(listOf("An: Chốt lịch họp lúc 14:30 thứ sáu."), digest.highlights)
        assertEquals(listOf("Vy: Mình sẽ gửi báo cáo trước 12h."), digest.followUps)
        assertEquals(listOf("An: Ai phụ trách phần demo?"), digest.questions)
        assertFalse(digest.filtered)
    }

    @Test fun recognizesUnpunctuatedSpeechAndKeepsNegations() {
        val digest = ConversationDigest.summarize("chúng ta thống nhất họp sáng mai\nmình sẽ gửi tài liệu\n" +
            "ai sẽ phụ trách hậu cần\nkhông cần gửi tài liệu nữa")
        assertEquals(2, digest.highlights.size)
        assertTrue(digest.followUps.isEmpty())
        assertEquals("không cần gửi tài liệu nữa", digest.highlights.last())
        assertEquals(listOf("ai sẽ phụ trách hậu cần"), digest.questions)
    }

    @Test fun splitsParagraphAndPreservesAttribution() {
        val result = ConversationDigest.summarize("Alex: We agreed on Friday. I will bring the slides. Can you join?")
        assertEquals(listOf("Alex: We agreed on Friday."), result.highlights)
        assertEquals(listOf("Alex: I will bring the slides."), result.followUps)
        assertEquals(listOf("Alex: Can you join?"), result.questions)
    }

    @Test fun dropsProtectedTurnsBeforeSegmentation() {
        val result = ConversationDigest.summarize("My password is. BlueBerry!\nOTP: 1234\nMomo: Thông báo mới\n" +
            "Email alice@example.org\nLinh: Họp phòng B.")
        assertEquals(Digest(listOf("Linh: Họp phòng B."), emptyList(), emptyList(), true), result)
    }

    @Test fun prioritizesDecisionsAndDatesOverRepeatedUpdates() {
        val result = ConversationDigest.summarize("Chốt dùng bản B.\nHọp ngày 15/08.\n" +
            "Đã thử nghiệm bản mới\n".repeat(1500) + "đã thử nghiệm bản mới!\nCuối buổi.")
        assertEquals(listOf("Chốt dùng bản B.", "Họp ngày 15/08.", "Đã thử nghiệm bản mới"), result.highlights)
    }

    @Test fun supportsLongSingleParagraphAndProtectsWindowBoundary() {
        assertTrue(ConversationDigest.summarize("Project discussion. ".repeat(1600)).highlights.isNotEmpty())
        val hidden = ConversationDigest.summarize("x ".repeat(1498) + "password is sensitive")
        assertEquals(Digest(emptyList(), emptyList(), emptyList(), true), hidden)
    }

    @Test fun skipsEmptyAndOversizedInputs() {
        val empty = Digest(emptyList(), emptyList(), emptyList(), false)
        assertEquals(empty, ConversationDigest.summarize(" \nXin chào!\nHi\n👍\nA: OK.\n"))
        assertEquals(empty.copy(filtered = true), ConversationDigest.summarize("x".repeat(60_001)))
    }

    @Test fun doesNotRepeatCredentialRepliesOrStandaloneCodes() {
        val result = ConversationDigest.summarize("Lan: Mật khẩu là:\nNam: BlueOcean\nMai: 4321\nLinh: Họp phòng B.")
        assertEquals(Digest(listOf("Linh: Họp phòng B."), emptyList(), emptyList(), true), result)
    }

    @Test fun doesNotConfuseClockWithSpeaker() {
        val result = ConversationDigest.summarize("We will meet at 14:30 tomorrow.")
        assertEquals(listOf("We will meet at 14:30 tomorrow."), result.followUps)
    }

    @Test fun respectsCancellation() {
        Thread.currentThread().interrupt()
        try {
            ConversationDigest.summarize("Meeting details.")
            fail()
        } catch (_: InterruptedException) {
            assertTrue(Thread.currentThread().isInterrupted)
        } finally {
            Thread.interrupted()
        }
    }

    @Test fun replacesChangedMeetingAndKeepsIndependentTask() {
        val digest = ConversationDigest.summarize("""
            Lan: Chốt họp lúc 9h sáng mai.
            Vy: Mình sẽ gửi lịch trình trước 8h.
            Lan: Đổi lịch họp sang 10h.
            Lan: Chốt lại họp lúc 9h sáng mai.
        """.trimIndent())
        assertEquals(listOf("Lan: Chốt lại họp lúc 9h sáng mai."), digest.highlights)
        assertEquals(listOf("Vy: Mình sẽ gửi lịch trình trước 8h."), digest.followUps)
    }

    @Test fun replacesOnlyTheNamedMeeting() {
        val digest = ConversationDigest.summarize("Họp nhóm A lúc 9h\nHọp nhóm B lúc 10h\nDời lịch họp nhóm A sang 11h")
        assertEquals(listOf("Họp nhóm B lúc 10h", "Dời lịch họp nhóm A sang 11h"), digest.highlights)
    }

    @Test fun keepsAmbiguousOrConditionalCorrectionsSeparate() {
        val digest = ConversationDigest.summarize("Họp lúc 9h\nHọp lúc 10h\nĐổi sang 11h")
        assertEquals(listOf("Họp lúc 9h", "Họp lúc 10h", "Đổi sang 11h"), digest.highlights)
        for (proposal in listOf("Nếu đổi lịch họp sang 11h", "Không đổi lịch họp sang 11h", "Đổi lịch họp sang 11h?")) {
            val result = ConversationDigest.summarize("Họp lúc 9h\n$proposal")
            assertTrue("Họp lúc 9h" in result.highlights)
        }
    }

    @Test fun acceptsImplicitTimeCorrectionOnlyNearASingleMeeting() {
        val topic = "An: Chốt họp lúc 8h."
        val correction = "Lan: Đổi sang 9h."
        assertEquals(listOf(correction), ConversationDigest.summarize("$topic\n$correction").highlights)
        val intervening = (1..13).joinToString("\n") { "Ghi chú mục $it" }
        assertTrue(topic in ConversationDigest.summarize("$topic\n$intervening\n$correction").highlights)
    }

    @Test fun preservesOtherSpeakersAndOtherTasks() {
        val result = ConversationDigest.summarize("""
            [08:00] Mai: Mình sẽ gửi báo cáo trước 11h.
            Lan: Mình sẽ gửi báo cáo.
            Mai: Mình sẽ gửi báo cáo cho nhóm kế toán.
            [09:00] Mai: Mình đã gửi báo cáo rồi.
        """.trimIndent())
        assertEquals(listOf("[09:00] Mai: Mình đã gửi báo cáo rồi."), result.highlights)
        assertEquals(listOf("Lan: Mình sẽ gửi báo cáo.", "Mai: Mình sẽ gửi báo cáo cho nhóm kế toán."), result.followUps)
    }

    @Test fun pendingTaskIsNotClosedByAQuestionOrDenial() {
        val task = "Lan: Mình sẽ nộp bài."
        val result = ConversationDigest.summarize("$task\nLan: Mình chưa nộp bài.\nAn: Nộp bài xong chưa")
        assertEquals(listOf(task), result.followUps)
        assertEquals(listOf("An: Nộp bài xong chưa"), result.questions)
        assertEquals(listOf("Lan: Mình chưa nộp bài."), result.highlights)
    }

    @Test fun recognizesEnglishUpdatesAndQuestionsWithoutPunctuation() {
        val digest = ConversationDigest.summarize("""
            We will meet at 9am tomorrow.
            Meeting moved to 11am.
            Alex: I will send the report by Friday.
            Alex: I sent the report.
            Can we meet online
        """.trimIndent())
        assertEquals(listOf("Meeting moved to 11am.", "Alex: I sent the report."), digest.highlights)
        assertTrue(digest.followUps.isEmpty())
        assertEquals(listOf("Can we meet online"), digest.questions)
    }

    @Test fun withdrawalMayBeReversed() {
        val result = ConversationDigest.summarize("I will send the report.\nNo need to send the report.\nI will send the report.")
        assertEquals(listOf("I will send the report."), result.followUps)
    }

    @Test fun hiddenUpdatesNeverAffectVisibleEvidence() {
        val task = "Mai: Mình sẽ gửi tài liệu."
        val result = ConversationDigest.summarize("$task\nMai: Mình đã gửi tài liệu. Mã OTP là 1423.")
        assertEquals(Digest(emptyList(), listOf(task), emptyList(), true), result)
    }

    @Test fun followsSpokenHoursAndCompletedWork() {
        val result = ConversationDigest.summarize(
            "họp lúc tám giờ\nmình sẽ chuẩn bị slide\nđổi sang mười giờ\nmình đã chuẩn bị xong slide")
        assertEquals(listOf("đổi sang mười giờ", "mình đã chuẩn bị xong slide"), result.highlights)
        assertTrue(result.followUps.isEmpty())
    }

    @Test fun doesNotCancelOnARequestToKeepMeeting() {
        val result = ConversationDigest.summarize("Họp lúc 8h\nĐừng hủy cuộc họp")
        assertEquals(listOf("Họp lúc 8h", "Đừng hủy cuộc họp"), result.highlights)
    }
}

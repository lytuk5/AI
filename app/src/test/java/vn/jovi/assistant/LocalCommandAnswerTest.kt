package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class LocalCommandAnswerTest {
    @Test fun answersWithoutNetworkOrModel() {
        val local = LocalCommandAnswer()
        assertTrue(local.resolve("Tính 17 + 25", true, 20)?.contains("42") == true)
        assertTrue(local.resolve("Giải thích cách tính", true, 22)?.contains("42") == true)
        assertNull(local.resolve("Giải thích cách tính", true, 45_020))
        assertTrue(local.resolve("What is 9 plus 8?", false, 99)?.contains("17") == true)
        assertNull(local.resolve("Show steps", false, 50))
        val answer = local.resolve("Thủ đô của Việt Nam là gì?", true, 54)
        assertTrue(answer.orEmpty(), answer?.contains("Hà Nội") == true)
        assertTrue(local.resolve("Thành phố đó thuộc miền nào?", true, 55)?.contains("miền Bắc") == true)
        local.clear()
        assertNull(local.resolve("Thành phố đó thuộc miền nào?", true, 56))
    }

    @Test fun currentTimeIsNotAConversionOfSevenHours() {
        val local = LocalCommandAnswer()
        for (input in listOf("bây giờ là mấy giờ", "Bây giờ mấy giờ?", "bay gio la may gio",
                "Cho tôi biết bây giờ là mấy giờ rồi?")) {
            assertNotNull(local.resolve("3 + 4", true, 1))
            assertNull(input, local.resolve(input, true, 2))
            assertEquals(input, QuestionRoute.TIME, QuestionRoute.classify(input))
            assertNull(local.resolve("Giải thích cách tính", true, 3))
        }
        assertNotNull(local.resolve("bảy giờ bằng bao nhiêu phút", true, 4))
    }

    @Test fun neverDispatchCommandsOrReusePrivateText() {
        val local = LocalCommandAnswer()
        for (t in listOf("Mở YouTube", "Gọi mẹ", "Nhắn An là 7 + 8", "Đừng mở Facebook",
                "Hủy", "Giảm âm lượng xuống 30%", "Bật Bluetooth", "Thời tiết ở Hà Nội",
                "Mã OTP của tôi là 552498", "Tell me my password", "What is my schedule?")) {
            assertNotNull(local.resolve("3 + 4", true, 1))
            assertNull(t, local.resolve(t, true, 2))
            assertNull(local.resolve("Giải thích cách tính", true, 3))
        }
    }

    @Test fun privatePreferencesNeverBecomeWebLookupsOrArchiveCandidates() {
        for (q in listOf("Lịch học của tôi ngày mai là gì?", "Bạn còn nhớ gì về mình?",
                "Tôi thích gì?", "Sở thích của anh là gì?", "Đọc ghi chú của tui",
                "What do you remember about me?", "What is my work schedule?",
                "What is my favourite food?")) {
            assertTrue(q, SensitiveData.privateQuery(q))
            assertFalse(q, GeminiQuestion.usesNetwork(q))
        }
        assertFalse(SensitiveData.privateQuery("Thời khóa biểu là gì?"))
    }

    @Test fun clearCorrectionOnlyRetainsOneReviewedTarget() {
        for (spoken in listOf("Jovi ơi, mở Facebook… à thôi, mở YouTube đi.",
                "Mo Facebook... a thoi mo Youtube di", "mở Facebook à nhầm mở YouTube nhé")) {
            val input = CommandSession.request(spoken)
            val revised = SpokenRevision.parse(input)
            assertNotNull(input, revised)
            assertFalse(input, revised.cancelled())
            assertEquals("YouTube", revised.steps().single().app())
            assertTrue(revised.steps().single().needsConfirmation())
            assertFalse(CommandSession.simpleLaunch(input))
        }
        for (tail in listOf("", "hủy", "mở Youtube đi?", "chuyển tiền", "mở Zalo rồi gọi mẹ",
                "mở YouTube à thôi mở Facebook", "mở MoMo", "đừng mở YouTube")) {
            val plan = SpokenRevision.parse("mở Facebook… à thôi, $tail")
            assertTrue(tail, plan.cancelled() && plan.steps().isEmpty())
        }
    }
}

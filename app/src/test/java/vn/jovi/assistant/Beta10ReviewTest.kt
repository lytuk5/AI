package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class Beta10ReviewTest {
    @Test fun phoneGroupsStayLocalAcrossLookupPaths() {
        for (value in listOf("090/123/4567", "090_123_4567", "090:123:4567", "０９０／１２３／４５６７", "09\u200B0/123/4567")) {
            val query = "Thông tin về $value là gì?"
            assertTrue(value, SensitiveData.privateQuery(query))
            assertFalse(value, GeminiQuestion.usesNetwork(query))
            assertEquals(value, QuestionRoute.PRIVATE, QuestionRoute.classify(query))
            assertTrue(value, SensitiveData.privateAnswer(query))
            assertTrue(value, SensitiveData.protectedContent(query))
        }
        assertFalse(SensitiveData.privateQuery("Việt Nam năm 2026 có bao nhiêu tỉnh?"))
    }

    @Test fun contextDoesNotAcceptAnInvisibleMessage() {
        for (value in listOf("\u200B\uFEFF", "\u200D", "\u00AD", " \u2060 ", "\u0301")) {
            assertFalse(AiPrompt.hasQuestion(value))
        }
        assertTrue(AiPrompt.hasQuestion("👩‍💻"))
        assertTrue(AiPrompt.hasQuestion("Chào Jovi"))
    }

    @Test fun offlineModeDoesNotClaimToPerformCommonCommands() {
        for (value in listOf("Gọi mẹ", "Gọi cho bố", "goi dien cho Lan", "nhac toi uong nuoc luc 8 gio",
                "Đặt lời nhắc uống thuốc", "Hãy mở máy ảnh", "Tắt Wi-Fi", "Bật Bluetooth", "Please open the camera",
                "Remind me to drink water", "Turn on the flashlight", "Set a reminder for tomorrow")) {
            assertNotNull(value, AiPrompt.capabilityReply(value, true))
        }
        for (value in listOf("Gọi tên một số loài hoa", "Gọi hàm trong Java như thế nào?",
                "Cách mở máy ảnh", "Dịch câu gọi cho mẹ", "Explain how to set a reminder",
                "Nhạc tôi yêu thuộc thể loại nào?", "Mở bài cho bài văn về mùa xuân")) {
            assertNull(value, AiPrompt.capabilityReply(value, true))
        }
    }

    @Test fun threeDayWeatherInBothLanguagesStaysOutOfOfflineGeneration() {
        for (value in listOf("Thời tiết ngày kia ở Huế?", "Ngày mốt Đà Nẵng có mưa không?",
                "thoi tiet ha noi hom nay", "Weather in Hanoi now?", "Dự báo thời tiết Đà Nẵng", "Mai Hà Nội có mưa không?")) {
            assertNotNull(value, AiPrompt.capabilityReply(value, true))
        }
        for (value in listOf("Dịch câu thời tiết hôm nay", "How does weather forecasting work?",
                "Viết một đoạn văn về thời tiết hôm nay", "Nhiệt độ sôi của nước là bao nhiêu?",
                "Giải thích khái niệm thời tiết", "Dự báo thời tiết là gì?")) {
            assertNull(value, AiPrompt.capabilityReply(value, true))
        }
    }

    @Test fun historyRejectsOutOfWindowFutureRecordsAfterClockChange() {
        val now = 2_000_000_000_000L
        val normal = Turn("Hồ Gươm", "Hà Nội", now)
        val future = normal.copy(time = now + 86400000)
        assertEquals(listOf(normal), ChatStore.recent(listOf(normal, future), now))
    }
}

package vn.jovi.assistant

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class OfflineRepliesTest {
    @Test fun directAppRequestsAreNotHandedToTheModel() {
        for (q in listOf("Mo Google Maps", "Mở bản đồ", "Jovi ơi, mở giúp mình Google Maps nhé!",
                "Vui lòng mở ứng dụng Google Maps", "Mở camera", "Mở Google Maps", "Vào TikTok",
                "Jovi, bạn có thể mở Zalo giúp mình được không?", "Please open the camera",
                "Could you please launch Google Maps for me?", "Open WhatsApp", "Open Google Maps.")) {
            assertTrue(q, AiPrompt.capabilityReply(q, true)?.contains("chưa thực hiện") == true)
            assertTrue(q, AiPrompt.capabilityReply(q, false)?.contains("No action") == true)
        }
    }

    @Test fun directContactAndReminderRequestsRemainTextOnly() {
        for (q in listOf("Goi me", "Gọi Lan", "Gọi điện cho Minh", "goi minh anh", "Gọi anh Tuấn",
                "Nhắc mình đi học lúc 8 giờ", "Jovi ơi, hãy nhắn tin cho Lan", "Gửi SMS cho mẹ",
                "Call Alex", "Would you call Mary Jane please?", "Set a timer for 5 minutes",
                "Read my messages", "Send an email to Alex", "Remind me to call Mom")) {
            assertTrue(q, AiPrompt.capabilityReply(q, false)?.contains("No action") == true)
        }
    }

    @Test fun keepsQuestionsAboutActionsAndCreativeRequestsInChat() {
        for (q in listOf("Mở bài cho bài văn về mùa xuân", "Mở Google Maps có mất phí không?",
                "Mở Google Maps như thế nào?", "Mở Google Maps bằng Kotlin", "Mở bản đồ tư duy là gì?",
                "Gọi tên các loài hoa", "Gọi tôi là Nam", "Gọi hàm trong Python", "gọi API Gemini",
                "Gợi ý một bài hát", "Gói hàng", "Nhắc tôi công thức tính vận tốc", "Nhạc tôi yêu", "Dịch câu gọi cho mẹ",
                "How do I open Google Maps?", "Please translate open the camera",
                "Call me Alex", "Call a function in Kotlin", "Call by value", "Call stack",
                "Call of Duty", "Can you explain how to set a timer?", "Remind me what photosynthesis is",
                "Write an email to Alex", "What is the current time complexity of this code?")) {
            assertNull(q, AiPrompt.capabilityReply(q, true))
        }
    }

    @Test fun doesNotInventForecastsWithOrWithoutAnExplicitDay() {
        for (q in listOf("Thoi tiet Ha Noi ngay mai", "Thời tiết ở TP.HCM", "Thời tiết ở Đà Nẵng chiều nay", "Thời tiết hôm nay như thế nào?",
                "Trời có mưa ở Hà Nội không?", "Ở Hà Nội trời có mưa không?", "Hà Nội có mưa không?",
                "Nhiệt độ ở Huế hôm nay là bao nhiêu?", "Ngày mốt trời mưa không?",
                "Will it rain in Hanoi?", "Is it raining in Hue?", "What's the weather in Da Nang?",
                "Weather tomorrow", "Temperature in London")) {
            assertTrue(q, AiPrompt.capabilityReply(q, true)?.contains("dự báo") == true)
            assertTrue(q, AiPrompt.capabilityReply(q, false)?.contains("forecast") == true)
        }
    }

    @Test fun avoidsConfidentClaimsAboutLiveData() {
        for (q in listOf("Giá vàng hôm nay", "Tỷ giá USD hiện tại?", "Tin tức mới nhất",
                "Latest news today", "What's the current price of gold?", "Bitcoin price now")) {
            assertTrue(q, AiPrompt.capabilityReply(q, false)?.contains("live updates") == true)
        }
        for (q in listOf("Pin còn bao nhiêu?", "What's my battery level?", "Âm lượng hiện tại")) {
            assertTrue(q, AiPrompt.capabilityReply(q, true)?.contains("Trang chủ") == true)
        }
    }

    @Test fun keepsEducationalAndOtherUnrelatedQuestionsInChat() {
        for (q in listOf("Dự báo thời tiết là gì?", "Thời tiết và khí hậu", "Vì sao trời mưa?",
                "Vì sao hôm nay Hà Nội có mưa?", "Giải thích tỷ giá hôm nay", "Nhiệt độ sôi của nước",
                "Kể một câu chuyện về thời tiết hôm nay", "Viết chương trình dự báo thời tiết",
                "What is weather?", "Weather balloons", "Hôm nay có mua bánh không?", "Thời tiết ảnh hưởng đến cây trồng", "How does weather forecasting work?", "Translate 'Will it rain tomorrow?'",
                "Write a poem about the weather", "Weather API in Python", "How is the weather measured?",
                "What is an exchange rate?", "What is the boiling point of water?", "What is time?")) {
            assertNull(q, AiPrompt.capabilityReply(q, false))
        }
    }

    @Test fun deviceClockIsReadAfreshInsteadOfAskingTheModelForToday() {
        val before = LocalDateTime.of(2028, 2, 29, 23, 59)
        val after = before.plusMinutes(1)
        assertTrue(OfflineReplies.reply("Bây giờ là mấy giờ rồi?", true, before)!!.contains("23:59"))
        assertTrue(OfflineReplies.reply("Hôm nay là ngày mấy?", true, before)!!.contains("29/02/2028"))
        assertTrue(OfflineReplies.reply("What time is it?", false, after)!!.contains("00:00"))
        assertTrue(OfflineReplies.reply("What day is it today?", false, after)!!.contains("1 March 2028"))
    }

    @Test fun deviceControlsStayOutOfTheGeneratorButDiscussionsPassThrough() {
        for (q in listOf("Tăng âm lượng lên 50%", "Giảm độ sáng xuống 30%", "Tạm dừng nhạc",
                "Tăng âm lượng", "Volume down", "Next track", "Jovi ơi, tăng âm lượng giúp mình")) {
            assertTrue(q, AiPrompt.capabilityReply(q, true)?.contains("chưa thực hiện") == true)
        }
        for (q in listOf("Cách tăng âm lượng lên 50%", "Tại sao độ sáng thay đổi?",
                "Viết chương trình tạm dừng nhạc", "Explain volume down")) {
            assertNull(q, AiPrompt.capabilityReply(q, true))
        }
        assertTrue(AiPrompt.capabilityReply("Tỷ số trận Việt Nam hôm nay?", true)!!.contains("dữ liệu"))
    }
}

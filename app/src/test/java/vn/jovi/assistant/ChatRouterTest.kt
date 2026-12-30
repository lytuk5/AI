package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class ChatRouterTest {
    private fun route(q: String, history: List<AiExchange> = emptyList(), enabled: Boolean = true) =
        ChatRouter.route(q,true,"Jovi",history,enabled)

    private fun ask(q: String, history: List<AiExchange> = emptyList(), enabled: Boolean = true): List<AiExchange> {
        val result = route(q,history,enabled)
        requireNotNull(result.text) { q }
        return result.record(history, AiExchange(q, result.text), enabled)
    }

    @Test fun citedFactSurvivesSafeMathButDoesNotSendTheCalculationToQwen() {
        val facts = ask("Thủ đô của Việt Nam là gì?")
        assertTrue(facts.last().answer.contains("Hà Nội"))
        val recent = ask("125 x 8", facts)
        val follow = ask("Thành phố đó thuộc miền nào?",recent)
        assertTrue(follow.last().answer.contains("miền Bắc"))
        assertTrue(follow.last().answer.contains("Nguồn"))
        assertTrue(ask("Giải thích cách tính",follow).last().answer.contains("1000"))
        val prompt = mutableListOf<String>()
        AiPrompt.tokens(follow, "Cho ví dụ", true) { prompt += it; intArrayOf(1) }
        assertFalse(prompt.last().contains("125"))
    }

    @Test fun explanationKeepsPriorSubjectAndDoesNotWeakenTheDigitFilter() {
        val initial = ask("Thủ đô của Việt Nam là gì?")
        val calculation = ask("125 x 8", initial)
        val explained = ask("Giai thich cach tinh", calculation)
        assertTrue(explained.last().skipForContext)
        assertFalse(explained.last().useAsContext)
        assertTrue(ask("Thanh pho do thuoc mien nao", explained).last().answer.contains("miền Bắc"))
        assertTrue(ask("Thành phố đó nằm ở miền nào của Việt Nam?", explained).last().answer.contains("miền Bắc"))
        assertFalse(AiPrompt.contextAllowed("12345\n67890"))
        assertFalse(AiPrompt.contextAllowed("mã xác nhận 123456"))
        val hidden = AiPrompt.record(explained,AiExchange("Số điện thoại 0912345678","ok"),true)
        assertFalse(route("Thanh pho do thuoc mien nao", hidden).text.orEmpty().contains("miền Bắc"))
    }

    @Test fun noMathOrSubjectRecoveryAfterPrivateTurnResetOrMemoryOff() {
        val previous = ask("125 x 8", ask("Thủ đô Việt Nam là gì?"))
        val private = AiPrompt.record(previous,AiExchange("Mã OTP là 123456","Ok"),true)
        val follow = "Thành phố đó thuộc miền nào?"
        for (items in listOf(emptyList(), private, AiPrompt.forgetContext(previous),
                ask("Bật đèn pin",previous), ask("125 x 8",previous,false))) {
            assertFalse(route(follow,items).text.orEmpty().contains("miền Bắc"))
            assertFalse(route("Giải thích cách tính",items).text.orEmpty().contains("1000"))
        }
        assertFalse(route(follow,previous,false).text.orEmpty().contains("miền Bắc"))
        assertFalse(route("Giải thích cách tính",previous,false).text.orEmpty().contains("1000"))
    }

    @Test fun distinguishesNewInformationFromSourcedPhysicalFactsAndDiscussion() {
        for (q in listOf("Đội nào thắng trận tối nay?", "Giá vàng hôm nay", "Dự báo mưa ở Sài Gòn ngày mai",
            "Giảm âm lượng xuống một nửa", "Vặn nhỏ âm lượng", "Tôi muốn bật Bluetooth", "Bật chế độ im lặng")) {
            assertEquals(q, ChatRouter.Origin.LIMIT,route(q).origin)
        }
        for (q in listOf("Cách bật đèn pin trên Android?", "Làm sao giảm âm lượng?", "Viết hàm bật đèn pin bằng Kotlin",
            "Vì sao tôi không bật được Bluetooth?", "Viết một lời chúc sinh nhật")) {
            assertEquals(q, ChatRouter.Origin.MODEL,route(q).origin)
        }
        assertEquals(ChatRouter.Origin.KNOWLEDGE,
            route("Nước đóng băng ở bao nhiêu độ C dưới áp suất khí quyển tiêu chuẩn?").origin)
    }
}

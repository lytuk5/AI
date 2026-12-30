package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class OfflineReasoningTest {
    private fun route(q: String, h: List<AiExchange> = emptyList(), remember: Boolean = true) =
        ChatRouter.route(q, true, "Jovi", h, remember)

    private fun ask(q: String, h: List<AiExchange> = emptyList()): List<AiExchange> {
        val decision = route(q, h)
        val answer = requireNotNull(decision.text) { q }
        return decision.record(h, AiExchange(q, answer), true)
    }

    @Test fun precedenceParenthesesAndRoundingAreIndependentOfTheModel() {
        val examples = mapOf(
            "Tính 5*6+2" to "32",
            "Hai cộng ba nhân bốn" to "14",
            "Tính (hai cộng ba) nhân bốn" to "20",
            "Tính 1,5 × (3,2 - 2) + 2" to "3,8",
            "Tính (1/3 + 1/3 + 1/3) × 9" to "9",
            "Tính 2 ÷ 3 × 6" to "4",
            "Tính 6 / (2 - 5) + 1" to "-1",
            "Tính 1/3 + 2/3 + 1/7" to "8/7",
            "Tính 20 - 3 - 4" to "13",
            "10 - 2 - 3" to "5",
            "Tính 80 / 4 / 5" to "4",
            "Tính âm hai nhân (ba trừ tám)" to "10"
        )
        for ((q, expected) in examples) {
            val answer = requireNotNull(route(q).text) { q }
            assertEquals(q, expected, answer.substringAfterLast(" = "))
        }
        assertEquals("Không thể chia cho 0.", route("Tính 10 ÷ (3 - 3) + 1").text)
        val steps = ask("Giải thích cách tính", ask("2 + 3 × 4")).last().answer
        assertTrue(steps, steps.startsWith("3 × 4 = 12\n2 + 12 = 14"))
        assertTrue(QuickAnswer.resolve("Calculate (3.5 + 1.5) times 2", false)!!.endsWith("= 10"))
    }

    @Test fun integerExpressionsAgreeAcrossASmallGrid() {
        for (a in 1..10) for (b in 1..5) for (c in 0..7) {
            val simple = "Tính $a cộng $b nhân $c"
            val grouped = "Tính ($a + $b) × $c"
            assertEquals(simple, (a + b * c).toString(), QuickAnswer.resolve(simple, true)?.substringAfterLast(" = "))
            assertEquals(grouped, ((a + b) * c).toString(), QuickAnswer.resolve(grouped, true)?.substringAfterLast(" = "))
        }
    }

    @Test fun sequentialPercentagesAreAppliedToTheUpdatedValue() {
        val cases = mapOf(
            "80.000 đồng giảm 20% rồi giảm tiếp 10% còn bao nhiêu?" to "57.600 đồng",
            "100 tăng 10% rồi giảm 10%" to "99",
            "Hai trăm giảm mười phần trăm sau đó tăng thêm năm phần trăm" to "189",
            "12,5 tăng 10%, rồi tăng 10%" to "15,125"
        )
        for ((q, expected) in cases) assertEquals(q, expected, route(q).text?.substringAfterLast(" = "))
        assertTrue(route("80 giảm 50% rồi giảm 110%").text!!.contains("kiểm tra"))
        assertEquals(ChatRouter.Origin.LIMIT, route("Còn 25%?", ask(cases.keys.first())).origin)
    }

    @Test fun notAnEvaluatorForSubstringsDatesOrCommands() {
        for (q in listOf("5*6+2", "2026-12-30", "30/12/2026", "20/10-21/10", "30 / 12 / 2026",
                "Mở ứng dụng (1 + 2) × 3", "12 ÷ (4 - 4) rồi gọi mẹ", "Tính 4 + 2 * 3 ; exit",
                "Tính 2(3 + 1)", "Tính (4 + 2", "Tính 4 + (3 × 2))",
                "Tính " + "(".repeat(15) + "1+2" + ")".repeat(15))) {
            assertNull(q, QuickAnswer.resolve(q, true))
        }
    }

    @Test fun convertsSpokenAndMixedMeasurementsOnlyWhenDimensionsAgree() {
        val examples = mapOf(
            "Hai giờ rưỡi bằng mấy phút?" to "150 phút",
            "2 giờ 15 phút bằng bao nhiêu giây?" to "8100 giây",
            "Đổi một giờ ba mươi phút sang phút" to "90 phút",
            "Hai phẩy năm lít bằng bao nhiêu ml?" to "2500 ml",
            "1kg 250g đổi ra gam" to "1250 g",
            "Đổi 2,5 km sang m" to "2500 m",
            "Một tuần bằng mấy giờ?" to "168 giờ",
            "Đổi 12 cm ra mét" to "0,12 m"
        )
        for ((q, expected) in examples) assertEquals(q, expected, route(q).text?.substringAfterLast(" = "))
        assertTrue(route("1 giây bằng mấy phút").text!!.contains("≈"))
        assertTrue(route("1 lít bằng mấy kg").text!!.contains("khác loại"))
        for (q in listOf("Đặt hẹn 2 giờ 30 phút", "Đổi 2 giờ sang phút rồi nhắn mẹ",
                "2 giờ và 3 người bằng mấy phút", "1 tháng bằng mấy ngày", "1 ngày trên Sao Hỏa bằng mấy giờ")) {
            assertNull(q, QuantityConversion.solve(q))
        }
        assertEquals(ChatRouter.Origin.KNOWLEDGE, route("Một giờ có bao nhiêu phút").origin)
    }

    @Test fun revisesOnlyASafeLocalCalculationWithItsOriginalBase() {
        val initial = ask("80.000 đồng giảm 15%")
        val discount = ask("Còn 20% thì sao?", initial)
        assertTrue(discount.last().answer.endsWith("64.000 đồng"))
        val again = ask("Vậy còn 25%?", discount)
        assertTrue(again.last().answer.endsWith("60.000 đồng"))
        assertTrue(ask("Giải thích cách tính", again).last().answer.contains("25% × 80.000 đồng"))
        val units = ask("2 giờ rưỡi bằng bao nhiêu phút")
        val seconds = ask("Đổi sang giây", units)
        assertTrue(seconds.last().answer.endsWith("9000 giây"))
        assertTrue(ask("Giải thích cách tính", seconds).last().answer.contains("2,5 × 3600"))
        val minute = ask("Còn giây thì sao?", ask("1 giờ bằng mấy phút"))
        assertTrue(minute.last().answer.endsWith("3600 giây"))
        assertTrue(ask("Giải thích cách tính", minute).last().answer.contains("1 × 3600"))
        assertTrue(ask("Còn 15%?", ask("20% của 200")).last().answer.endsWith("30"))
        for (old in listOf(emptyList(), AiPrompt.forgetContext(initial),
                AiPrompt.record(initial, AiExchange("Mã OTP 123456", "OK"), true),
                ask("Ai viết Truyện Kiều?", initial),
                listOf(AiExchange("20% của 80000", "giả lập")))) {
            assertEquals(ChatRouter.Origin.LIMIT, route("Còn 25%?", old).origin)
        }
        assertEquals(ChatRouter.Origin.LIMIT, route("Còn 25%?", initial, false).origin)
        assertEquals(ChatRouter.Origin.LIMIT, route("Đổi sang giây", units, false).origin)
    }

    @Test fun ellipsisRequiresAnExactSourcedFactInTheRightCategory() {
        val author = ask("Ai viết Truyện Kiều?")
        assertTrue(ask("Sinh năm nào?", author).last().answer.contains("1765"))
        assertTrue(ask("Vậy còn quê ở đâu?", author).last().answer.contains("Hà Tĩnh"))
        assertTrue(ask("Còn chu vi thì sao?", ask("Diện tích hình vuông")).last().answer.contains("P = 4"))
        assertTrue(ask("Còn CSS thì sao?", ask("HTML là gì")).last().answer.contains("Cascading Style Sheets"))
        assertTrue(ask("Nằm ở đâu?", ask("Thủ đô Việt Nam")).last().answer.contains("miền Bắc"))
        assertEquals(author.last().answer, ask("Nguồn ở đâu?", author).last().answer)
        assertEquals(ChatRouter.Origin.LIMIT, route("Nguồn ở đâu?", AiPrompt.forgetContext(author)).origin)
        assertNull(OfflineKnowledge.followUp("Còn chu vi?", author.last().answer, true))
        assertNull(OfflineKnowledge.followUp("Sinh năm nào?", author.last().answer + " Thêm nội dung.", true))
    }

    @Test fun generatedNumbersAndSourcesCannotBePresentedAsPartOfAReference() {
        val q = "Giải thích CPU là gì?"
        val ref = requireNotNull(OfflineReference.retrieve(q, null, true))
        val explanation = OfflineReference.present(AiExchange(q, "Bộ xử lý thực thi lệnh."), ref, true)
        val history = AiPrompt.record(emptyList(), explanation, true)
        assertEquals(ref, ask("Nguồn ở đâu?", history).last().answer)
        assertNull(AiPrompt.forgetContext(history).single().reference)
        assertNull(AiPrompt.record(emptyList(), explanation, false).single().reference)
        val water = requireNotNull(OfflineKnowledge.answer("Nước sôi ở mấy độ?", true))
        assertEquals(water, OfflineReference.present(AiExchange(q, "Nước sôi ở 212°C."), water, true).answer)
        for (invented in listOf("CPU có 19 lõi.", "Nguồn: trang riêng.", "Đọc https://example.com", "Theo 3 tài liệu.")) {
            val result = OfflineReference.present(AiExchange(q, invented, capped = true), ref, true)
            assertEquals(ref, result.answer)
            assertFalse(result.capped)
        }
        assertEquals("Giải thích", OfflineReference.present(AiExchange(q, "Giải thích"), ref + " khác", true).answer)
    }

    @Test fun liveQuotesAndUnverifiedBiographicalAnswersDoNotReachTheGenerator() {
        for (q in listOf("Tổng thống Mỹ hiện nay là ai?", "Who is the current prime minister of Canada?",
                "100 USD bằng bao nhiêu VND?", "Giá vàng bao nhiêu một chỉ?", "Convert 2 USD to VND",
                "Giải thích Nguyễn Dữ sinh năm nào?", "How many moons does Mars have?", "Ai sáng tác tác phẩm X?")) {
            assertEquals(q, ChatRouter.Origin.LIMIT, route(q).origin)
        }
        for (q in listOf("Tỷ giá là gì?", "Giải thích CPU là gì?", "How do I convert USD to VND in Kotlin?",
                "Viết một bài thơ về giá vàng hôm nay")) {
            assertEquals(q, ChatRouter.Origin.MODEL, route(q).origin)
        }
    }
}

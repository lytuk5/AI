package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class EverydayMathTest {
    private fun answer(question: String): String {
        val d = ChatRouter.route(question, true, "Jovi", emptyList(), false)
        assertEquals(question, ChatRouter.Origin.CALCULATION, d.origin)
        return requireNotNull(d.text)
    }

    @Test fun totalDiscountShippingChangeAndSplittingAreDifferentQuestions() {
        val examples = mapOf(
            "Mua ba quyển vở, mỗi quyển mười hai nghìn đồng và hai cây bút, mỗi cây 5k. Tổng cộng hết bao nhiêu tiền?" to "46.000 đồng",
            "Mua 2 ly cà phê 25k/ly và 1 cái bánh giá 15k hết bao nhiêu?" to "65.000 đồng",
            "Mua 2 ly cà phê 25k/ly và 2 bánh 15k/cái, cả đơn giảm 10% rồi cộng thêm tiền ship 5k hết bao nhiêu?" to "77.000 đồng",
            "Mua 3 cây bút mỗi cây 5k cộng thêm 10k tiền ship hết bao nhiêu?" to "25.000 đồng",
            "Mua 2,5kg táo giá 32.000đ/kg thì phải trả bao nhiêu tiền?" to "80.000 đồng",
            "Một chiếc áo giá 250.000 đồng được giảm 20%, phải trả bao nhiêu?" to "200.000 đồng",
            "Mua hai chiếc áo giá 50k mỗi chiếc giảm 20% cộng phí ship 10k, tổng cộng bao nhiêu?" to "90.000 đồng",
            "Minh co 100k mua 3 cai banh moi cai 20k con lai bao nhieu?" to "40.000 đồng",
            "Mua 3 cái bánh mỗi cái 20k, đưa 50k thì thối lại bao nhiêu?" to "thiếu 10.000 đồng",
            "Hóa đơn 120k chia đều cho 3 người, mỗi người phải trả bao nhiêu tiền?" to "40.000 đồng",
            "Hóa đơn 100k chia cho 3 bạn, mỗi bạn đóng bao nhiêu?" to "33.333 đồng. Còn 1 đồng",
            "Mua 2 chai nước mỗi chai 10k giảm 100% thì còn bao nhiêu?" to "0 đồng"
        )
        for ((q, target) in examples) {
            val out = answer(q)
            assertTrue("$q => $out", target in out)
        }
    }

    @Test fun receiptsAreRevisedFromOriginalQuantitiesWithoutForwardingTheBill() {
        val q = "Mua 2 ly trà sữa mỗi ly 25k giảm 10% thêm phí ship 5k hết bao nhiêu?"
        val decision = ChatRouter.route(q, true, "Jovi", emptyList(), true)
        val history = decision.record(emptyList(), AiExchange(q, requireNotNull(decision.text)), true)
        assertTrue(history.last().skipForContext)
        assertFalse(history.last().useAsContext)
        fun revise(remember: Boolean) = ChatRouter.route("Còn 20%?", true, "Jovi", history, remember)
        assertTrue(revise(true).text.orEmpty().contains("45.000 đồng"))
        assertEquals(ChatRouter.Origin.LIMIT, revise(false).origin)
        val local = LocalCommandAnswer()
        assertTrue(local.resolve(q, true, 0).orEmpty().contains("50.000 đồng"))
        assertTrue(local.resolve("Còn 20%?", true, 100).orEmpty().contains("45.000 đồng"))
        val steps = local.resolve("Giải thích cách tính", true, 101).orEmpty()
        assertTrue(steps, "20% × 50.000 đồng = 10.000 đồng" in steps)
        assertTrue(steps, "40.000 đồng + 5.000 đồng = 45.000 đồng" in steps)
        assertNull(local.resolve("Còn 25%?", true, 45_000))
    }

    @Test fun uniformMotionAndElapsedTimeUseTheRequestedUnits() {
        val examples = mapOf(
            "Đi 120 km với vận tốc 60 km/h mất bao lâu?" to "2 giờ",
            "Xe chạy 45 km/h trong 2 giờ 30 phút đi được bao nhiêu km?" to "112,5 km",
            "Một ô tô đi 120km trong 1 giờ rưỡi. Hỏi vận tốc trung bình là bao nhiêu?" to "80 km/h",
            "Di 3 km voi toc do 12 km/h thi mat bao nhieu phut?" to "15 phút",
            "Đi mười lăm cây số với vận tốc ba mươi ki lô mét trên giờ mất bao lâu?" to "30 phút",
            "Xe đi 20 km trong 30 phút vận tốc trung bình là bao nhiêu km/h?" to "40 km/h",
            "Xe đi với tốc độ 90 km/h trong 30 giây đi được bao nhiêu km?" to "0,75 km",
            "Xe chạy trong 30 phút với vận tốc 40 km/h được bao nhiêu km?" to "20 km",
            "Đi 8km với 20km/h mất bao lâu?" to "24 phút",
            "Di 1km voi toc do 80km/h mat bao nhieu giay?" to "45 giây",
            "Từ 8 giờ 15 đến 10 giờ 30 là bao lâu?" to "2 giờ 15 phút",
            "Từ 22:40 đến 1:05 hôm sau là bao nhiêu phút?" to "145 phút",
            "Từ 8h30 tới 9h là bao nhiêu giây?" to "1800 giây"
        )
        for ((q, target) in examples) {
            val out = answer(q)
            assertTrue("$q => $out", out.endsWith(target))
        }
    }

    @Test fun quantitiesAreTrackedPerOwnerAndPerTypeBeforeDivision() {
        val q = "Lan có 12 quả táo, mua thêm 8 quả rồi cho bạn 5 quả. Hỏi Lan còn lại bao nhiêu quả táo?"
        assertEquals("Có 15 quả táo.", answer(q))
        assertTrue(QuickAnswer.explain(q, true).orEmpty().startsWith("12 + 8 = 20\n20 − 5 = 15"))
        assertEquals("Có 41 viên kẹo.", answer("Có 4 hộp, mỗi hộp có 12 viên kẹo. Ăn hết 7 viên, còn bao nhiêu viên?"))
        assertEquals("Mỗi người được 7 viên bi. Còn dư 1 viên bi.",
            answer("Co ba tui, moi tui dung muoi vien bi, cho ban mot vien roi chia deu cho bon ban. Moi ban duoc may vien bi?"))
        assertTrue("nhiều hơn" in answer("Nam có 3 cây bút, cho bạn 4 cây rồi mua thêm 5 cây. Nam còn bao nhiêu cây?"))
        assertTrue("lớn hơn 0" in answer("Có 7 quả cam chia đều cho 0 người mỗi người được bao nhiêu quả cam?"))
        assertNull(QuickAnswer.resolve(q.replace("8 quả", "8 quả cam"), true))
        assertNull(QuickAnswer.resolve(q.replace("Hỏi Lan", "Hỏi Mai"), true))
        assertNull(QuickAnswer.resolve(q.replace("mua thêm", "Mai mua thêm"), true))
        assertNull(QuickAnswer.resolve(q.replace("mua thêm", "không mua thêm"), true))
    }

    @Test fun missingOrImplausibleInputsElicitClarification() {
        assertTrue("tốc độ" in answer("Đi 10 km mất bao lâu?"))
        assertTrue("quãng đường" in answer("Đi với vận tốc 20km/h mất bao lâu?"))
        assertTrue("kiểm tra" in answer("Đi 1km với vận tốc 0km/h mất bao lâu?"))
        assertTrue("hôm sau" in answer("Từ 23:15 đến 2:10 là bao lâu?"))
        assertTrue("kiểm tra" in answer("Từ 25:31 đến 28:90 là bao lâu?"))
        assertTrue("đơn giá" in answer("Mua 3 quả táo hết bao nhiêu tiền?"))
        assertTrue("giá mỗi món" in answer("Mua 3 quyển vở giá 20k hết bao nhiêu tiền?"))
        assertTrue("cả đơn" in answer("Mua 1 ly trà 15k và 1 bánh 20k giảm 10% hết bao nhiêu?"))
        assertTrue("kiểm tra" in answer("Mua 1 chiếc áo giá 99k giảm 120% còn bao nhiêu?"))
        assertTrue("số nguyên" in answer("Hóa đơn 120k chia cho 0 người mỗi người phải trả bao nhiêu?"))
    }

    @Test fun totalsAndTravelTimesAgreeWithIndependentIntegerArithmetic() {
        for (n in 1..12) for (v in 1..8) {
            val motion = "Đi ${n * v} km với vận tốc $v km/h mất bao nhiêu phút?"
            assertTrue(motion, QuickAnswer.resolve(motion, true).orEmpty().endsWith("= ${60 * n} phút"))
            val receipt = "Mua $n quyển vở mỗi quyển ${v}k giảm 25% thêm phí ship 2k hết bao nhiêu?"
            val total = (n * v * 750 + 2000).toString()
            val expected = total.dropLast(3) + "." + total.takeLast(3)
            assertEquals(receipt, "Tổng cộng $expected đồng.", QuickAnswer.resolve(receipt, true))
        }
    }

    @Test fun doNotExtractAQuestionFromACommandOrDiscardUnmodelledTerms() {
        for (q in listOf(
            "Nhắn mẹ mua 2 chai nước mỗi chai 10k hết bao nhiêu?",
            "Mua 2 chai nước mỗi chai 10k rồi gọi Lan hết bao nhiêu?",
            "Lan có 100k mua 2 cuốn vở mỗi cuốn 20k, An còn bao nhiêu?",
            "Lan mua 2 cuốn vở mỗi cuốn 20k, An đưa 100k thối lại bao nhiêu?",
            "Mua 2 chai nước và mở YouTube hết bao nhiêu?",
            "Mua 2 chai nước mỗi ly 10k hết bao nhiêu?",
            "Mua 2 chai nước mỗi chai 10 USD hết bao nhiêu?",
            "Mua 2 chai nước mỗi chai 10k hoặc 20k hết bao nhiêu?",
            "Mua 2 kg táo mỗi kg 20k và 3 kg cam hết bao nhiêu rồi gọi mẹ",
            "Mua 2 cái bánh mỗi cái 10k giảm 10% rồi tăng 5% hết bao nhiêu?",
            "Đặt hẹn từ 8h tới 9h là bao lâu?",
            "Từ 8h đến 9h hôm qua đã gọi bao nhiêu phút?",
            "Đi 30 km với vận tốc 40km/h nghỉ 20 phút mất bao lâu?",
            "Đến Đà Lạt đi 30km/h mất bao lâu?",
            "Đi 30 km với vận tốc 40km/h rồi mở YouTube mất bao lâu?",
            "Dịch câu mua 2 ly nước mỗi ly 10k bao nhiêu tiền?"
        )) {
            assertNull(q, QuickAnswer.resolve(q, true))
            assertNull(q, LocalCommandAnswer().resolve(q, true, 1))
        }
    }
}

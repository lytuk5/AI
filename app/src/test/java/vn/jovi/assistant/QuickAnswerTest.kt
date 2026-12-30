package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class QuickAnswerTest {
    @Test fun arithmeticUsesDecimalAndExplicitRounding() {
        assertTrue(QuickAnswer.reply("Tính 0,1 cộng 0,2", true)!!.endsWith("= 0,3"))
        assertEquals("19 × 6 = 114", QuickAnswer.reply("19 × 6", true))
        assertEquals("-2 * -4 = 8", QuickAnswer.reply("Calculate -2 * -4", false))
        assertTrue(QuickAnswer.reply("1 chia 3", true)!!.contains("≈"))
        assertTrue(QuickAnswer.reply("12 / 0", true)!!.contains("chia cho 0"))
    }
    @Test fun rejectsSubstringsDatesAndExecutableSyntax() {
        for (text in listOf("20/10","2026-12","5*6+2","50 + 7; x","1e9 * 4","nói về 1 + 2","đặt hẹn lúc 7")) {
            assertNull(text,QuickAnswer.reply(text,true))
        }
    }

    @Test fun wholeGroupAndComplementUseTheSamePopulationAndPredicate() {
        for ((size, denominator) in listOf(24 to 3, 20 to 4, 30 to 5, 36 to 3,
                18 to 2, 28 to 7, 35 to 5, 32 to 4)) {
            val q = "Một lớp có $size bạn, trong đó 1/$denominator số bạn đi xe đạp. Có bao nhiêu bạn "
            val part = size / denominator
            assertTrue(QuickAnswer.reply(q + "đi xe đạp?", true)!!.startsWith("Có ${part} bạn."))
            assertTrue(QuickAnswer.reply(q + "không đi xe đạp?", true)!!.startsWith("Còn lại ${size - part} bạn."))
        }
        val plan = "Nhóm có 45 sinh viên, 2/5 sinh viên học bơi. Hỏi có bao nhiêu sinh viên "
        assertTrue(QuickAnswer.reply(plan + "không học bơi?", true)!!.startsWith("Còn lại 27 sinh viên."))
        for (text in listOf(plan + "đi bộ?", plan + "học bơi và đi bộ?", plan + "học bơi hôm qua?",
                plan.replace("2/5", "1/0") + "học bơi?", plan.replace("học bơi", "không học bơi") + "không học bơi?")) {
            assertNull(text, QuickAnswer.reply(text, true))
        }
        assertTrue(QuickAnswer.reply(plan.replace("45", "46") + "học bơi?", true)!!.contains("kiểm tra lại"))
    }

    @Test fun spokenNumbersAndPercentagesAreWholeQuestionsOnly() {
        assertEquals("24 + 8 = 32", QuickAnswer.reply("Hai mươi tư cộng tám bằng bao nhiêu?", true))
        assertEquals("36 ÷ 4 = 9", QuickAnswer.reply("Tính 36 chia bốn", true))
        assertEquals("12,5% × 240 = 30", QuickAnswer.reply("12,5 phần trăm của 240", true))
        assertEquals("20% × 80 = 16", QuickAnswer.reply("20% của 80?", true))
        assertNull(QuickAnswer.reply("Tăng độ sáng lên 20%", true))
        assertNull(QuickAnswer.reply("nhắn ba cộng hai", true))
    }
}

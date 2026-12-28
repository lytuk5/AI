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
}

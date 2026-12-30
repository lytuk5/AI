package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

class VietnameseCalculationTest {
    private fun answer(text: String): String = requireNotNull(QuickAnswer.resolve(text, true)) { text }
    private fun explain(text: String): String = requireNotNull(QuickAnswer.explain(text, true)) { text }

    @Test fun thousandsDecimalsAndRealCurrency() {
        for (s in listOf("80.000", "80 000", "80\u00a0000", "80\u202f000", "80000",
            "tám mươi nghìn", "tám mươi ngàn", "80 nghìn")) {
            assertEquals(s, "15% × 80000 = 12000", answer("15% của $s"))
            assertEquals(s, "15% × 80.000 đồng = 12.000 đồng", answer("15% của $s đồng"))
        }
        assertEquals("1000 + 2000 = 3000", answer("1.000 + 2.000"))
        assertEquals("10% × 1500 = 150", answer("10% của 1.500"))
        assertEquals("1200,5 + 0,5 = 1201", answer("1.200,50 + 0,50"))
        assertEquals("1234567 + 1 = 1234568", answer("1.234.567 + 1"))
        assertEquals("1500 x 2 = 3000", answer("1.500 x 2"))
        assertEquals("0,125 × 2 = 0,25", answer("0.125 × 2"))
        assertEquals("1,25 + 2,5 = 3,75", answer("1.25 + 2,5"))
        assertTrue(answer("24.000đ trừ 30.000 VND").endsWith("= -6.000 đồng"))
        assertTrue(answer("1.500₫ nhân 4").endsWith("= 6.000 đồng"))
        assertTrue(answer("30.000 đồng chia 5.000 đồng").endsWith("= 6"))
        assertTrue(answer("100 đồng nhân 500 đồng").contains("Đơn vị"))
    }

    @Test fun spokenAmounts() {
        val samples = mapOf(
            "âm một trăm linh năm cộng hai nghìn" to "1895",
            "một trăm lẻ sáu chia cho hai" to "53",
            "hai triệu ba trăm nghìn năm trăm lẻ sáu trừ năm" to "2300501",
            "một tỷ hai triệu ba nghìn bốn trăm năm mươi sáu cộng một" to "1002003457",
            "năm phần trăm của một triệu hai trăm nghìn" to "60000",
            "một phẩy năm triệu chia hai" to "750000",
            "mười hai phẩy năm phần trăm của ba trăm hai mươi" to "40",
            "Tính giúp mình hai mươi tư nhân với hai mươi lăm" to "600",
            "100% của 2,3 triệu đồng" to "2.300.000 đồng",
            "một triệu không trăm linh hai cộng tám" to "1000010",
            "0,00000001 nhân 0,00000001" to "0,0000000000000001",
            "chín trăm chín mươi chín triệu chín trăm chín mươi chín nghìn chín trăm chín mươi chín cộng một" to "1000000000"
        )
        for ((q, expected) in samples) assertEquals(q, expected, answer(q).substringAfterLast("= "))
    }

    @Test fun numberAmbiguityIsHandledLocally() {
        for (number in listOf("1,234.56", "80.00.000", "80 00", "1 000.000", "1,2,3", "1,000,000",
            "1234.567", "hai triệu ba", "một nghìn ba triệu", "hai triệu ba trăm", "hai triệu 300", "một trăm hai", "1.000.00", "1,000000001")) {
            assertTrue(number, answer("Tính 10% của $number").startsWith("Cách viết số"))
            assertTrue(number, answer("$number + 2").startsWith("Cách viết số"))
        }
        assertEquals("1.5 + 1.25 = 2.75", QuickAnswer.resolve("1.5 + 1.25", false))
        assertNull(QuickAnswer.resolve("1,5 + 1", false))
    }

    @Test fun exactFractionsAndSteps() {
        assertEquals("1/2 + 2/3 = 7/6", answer("1/2 + 2/3"))
        assertTrue(answer("1/2 - 3/4").endsWith("= -1/4"))
        assertTrue(answer("1/2 ÷ -1/4").endsWith("= -2"))
        assertTrue(answer("3/5 nhân 5").endsWith("= 3"))
        assertTrue(answer("1 phần 2 cộng 2 phần 3").endsWith("= 7/6"))
        assertTrue(answer("một phần hai cộng hai phần ba").endsWith("= 7/6"))
        assertTrue(answer("một phần tư của tám mươi").endsWith("= 20"))
        assertTrue(answer("Tính hai phần ba cộng một phần tư.").endsWith("= 11/12"))
        assertTrue(answer("một trừ một phần tư").endsWith("= 3/4"))
        assertTrue(answer("một phần hai nhân một phần tư").endsWith("= 1/8"))
        assertTrue(answer("ba phần tư chia hai phần năm").endsWith("= 15/8"))
        assertTrue(answer("hai phần không cộng một phần tư").contains("chia cho 0"))
        assertTrue(answer("Tính 1/2-1/3").endsWith("= 1/6"))
        assertTrue(answer("hai phần năm của một trăm đồng").endsWith("= 40 đồng"))
        assertTrue(answer("2/5 của 1.500").endsWith("= 600"))
        assertTrue(answer("1/0 của 80").contains("chia cho 0"))
        assertTrue(answer("1/2 ÷ 0/2").contains("chia cho 0"))
        assertTrue(answer("5 chia 3").contains("≈"))
        assertTrue(answer("1/6 của 80").contains("≈"))
        assertTrue(explain("125 x 8").contains("1000"))
        assertTrue(explain("125 x 8").lines().size >= 2)
        assertTrue(explain("15% của 80.000").contains("1200000 ÷ 100 = 12000"))
        assertEquals(explain("15% của 80.000"), answer("Giải thích cách tính 15% của 80.000"))
    }

    @Test fun amountAfterDiscountIsDifferentFromDiscountAlone() {
        assertTrue(answer("80.000 đồng giảm 15% còn bao nhiêu tiền?").endsWith("= 68.000 đồng"))
        assertTrue(answer("80.000 đồng tăng 15% thành bao nhiêu?").endsWith("= 92.000 đồng"))
        assertTrue(answer("một triệu rưỡi đồng giảm giá mười phần trăm").endsWith("= 1.350.000 đồng"))
        assertTrue(answer("15% của 80k").endsWith("= 12000"))
        assertTrue(answer("3 phẩy 25 triệu đồng tăng 20%").endsWith("= 3.900.000 đồng"))
        assertTrue(answer("80.000 đồng giảm 110%").contains("kiểm tra lại"))
        assertTrue(explain("80.000 đồng giảm 15%").contains("15% × 80.000 đồng = 12.000 đồng"))
        assertTrue(explain("1/2 + 1/3").contains("(1 × 3 + 1 × 2) / (2 × 3)"))
        assertTrue(answer("1 / 100000000000000").endsWith("= 0,00000000000001"))
        assertFalse(answer("1 / 300000000000000").endsWith("≈ 0"))
        assertNull(QuickAnswer.resolve("Chỉnh âm lượng giảm 15%", true))
    }

    @Test fun incompleteProblemsDoNotInventData() {
        val prompt = "Một nhóm có 42 người, trong đó 4/7 số người lái ô tô. Có bao nhiêu người "
        for (query in listOf("đi xe máy?", "lái ô tô và đi xe máy?", "lái ô tô nhưng không đi xe máy?",
                "lái ô tô hoặc đi xe máy?", "lái ô tô nếu 1 học sinh đi bộ chuyển sang lái ô tô?")) {
            assertTrue(query, answer(prompt + query).contains("Chưa đủ dữ kiện"))
        }
        assertTrue(answer("Có 25 bạn, 1/3 số bạn đọc sách. Hỏi có bao nhiêu bạn đọc sách?").contains("kiểm tra lại"))
        assertTrue(answer("Có 25 bạn, 1/0 số bạn đọc sách. Hỏi có bao nhiêu bạn đọc sách?").contains("Mẫu số"))
        assertTrue(answer("Lớp có 45 học sinh, 2/5 học sinh nữ. Có bao nhiêu học sinh nam?").contains("27 học sinh"))
        val bike = "Một lớp có 24 bạn, trong đó 1/3 số bạn đi xe đạp. Có bao nhiêu bạn "
        assertTrue(answer(bike + "đi xe đạp nếu 2 bạn đi bộ chuyển sang đi xe đạp?").contains("10 bạn"))
        assertTrue(answer(bike + "không đi xe đạp nếu 2 bạn đi bộ chuyển sang đi xe đạp?").contains("14 bạn"))
        assertTrue(answer(bike + "đi xe đạp nếu 2 bạn đi xe đạp chuyển sang đi bộ?").contains("6 bạn"))
        assertTrue(answer(bike + "đi xe đạp nếu 17 bạn đi bộ chuyển sang đi xe đạp?").contains("vượt quá"))
        assertTrue(answer("Có 32 bạn, 3/4 số bạn có xe đạp. Hỏi có bao nhiêu bạn chưa có xe đạp?").contains("8 bạn"))
    }

    @Test fun ignoresDatesCommandsCodeAndInstructionText() {
        for (q in listOf("20/10", "20/10?", "2026-12?", "2026-12", "2026-12-30", "12/10/2026", "12/10-13/10", "x", "",
            "Đặt báo thức 7 giờ", "Tăng âm lượng lên 70%", "Bật đèn pin", "nhắn ba cộng hai",
            "Ba nhắn hai", "Nói về 2 + 2", "12/3 người", "1e9 * 4", "5*6+2", "2+2; exit",
            "500 * 4 cho tôi vào thứ hai", "1+2\nMở ứng dụng", "kết quả 1/2 + 1/2", "x".repeat(221),
            "12345678901234567890".repeat(12) + " + 1")) {
            assertNull(q, QuickAnswer.resolve(q, true))
            assertNull(q, QuickAnswer.explain(q, true))
        }
    }

    @Test fun percentageAcrossVietnameseRepresentations() {
        // Compare independent human-readable number formats against exact decimal arithmetic.
        val decimal = DecimalFormat("#,##0.########", DecimalFormatSymbols(Locale.forLanguageTag("vi-VN")))
        val values = listOf("1000", "1097", "2300", "12345", "59003", "80000", "125000", "1000000",
            "1500000", "8100001", "20000000", "105000100", "999999999", "5000000000", "-12456",
            "1000.25", "-1259.5", "90701.01", "70329.12", "400000.75")
        val rates = listOf("0", "0.25", "1", "5", "10", "12.5", "15", "33.33", "50", "99.9", "100", "125")
        for (value in values) {
            val x = BigDecimal(value)
            val formatted = decimal.format(x)
            val forms = setOf(value.replace('.', ','), formatted, formatted.replace('.', ' '),
                formatted.replace('.', '\u00a0'), formatted.replace('.', '\u202f'))
            assertEquals(5, forms.size)
            for (form in forms) for (rate in rates) {
                val r = BigDecimal(rate)
                val expected = (x * r).movePointLeft(2).stripTrailingZeros().toPlainString().replace('.', ',')
                val q = rate.replace('.', ',') + "% của $form"
                assertEquals(q, expected, answer(q).substringAfterLast("= "))
            }
        }
    }

    @Test fun complementsAndNegationsAcrossDifferentPopulations() {
        for (unit in listOf("bạn", "học sinh", "sinh viên", "người", "thành viên", "em")) {
            for (action in listOf("đạp xe", "học bơi", "đọc sách", "chơi cờ"))
                for ((n, d) in listOf(1 to 2, 1 to 3, 2 to 5, 3 to 7, 5 to 8, 7 to 9)) {
                    val total = 11 * d
                    for (given in listOf("", "không ")) for (target in listOf("", "không ")) {
                        val q = "Có $total $unit. $n/$d số $unit $given$action. Có mấy $unit $target$action?"
                        val part = n * 11
                        val expected = if (given == target) "Có $part $unit." else "Còn lại "+(total - part)+" $unit."
                        assertTrue(q, answer(q).startsWith(expected))
                    }
                }
        }
    }
}

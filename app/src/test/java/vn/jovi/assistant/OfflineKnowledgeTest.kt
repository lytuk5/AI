package vn.jovi.assistant

import java.text.Normalizer
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Six subject groups, questions with and without accents, and negative pairs
 * which differ in subject, measurement conditions, or user intent. */
@RunWith(Parameterized::class)
class OfflineKnowledgeTest(
    private val question: String, private val vi: Boolean, private val expected: String?
) {
    @Test fun exactClaimAndSource() {
        val answer = OfflineKnowledge.answer(question, vi)
        if (expected == null) {
            assertNull(question, answer)
            return
        }
        assertNotNull(question, answer)
        val parts = answer!!.split(if (vi) "\n\nNguồn: " else "\n\nSource: ")
        assertEquals(2, parts.size)
        assertTrue(parts.last().isNotBlank())
        assertTrue(answer, expected in parts.first())
        assertTrue(OfflineKnowledge.isGrounded(answer))
        assertFalse(OfflineKnowledge.isGrounded(parts.first()))
        assertFalse(answer.contains("https://"))
    }

    companion object {
        @JvmStatic @Parameterized.Parameters(name = "{index} {0}")
        fun cases() = buildList<Array<Any?>> {
            fun vi(expected: String, vararg variants: String) {
                for (q in variants) {
                    add(arrayOf(q, true, expected))
                    val plain = CommandParser.foldAccents(CommandParser.command(q))
                    if (plain != q.lowercase().removeSuffix("?")) add(arrayOf(plain, true, expected))
                }
            }
            fun en(expected: String, vararg variants: String) {
                for (q in variants) add(arrayOf(q, false, expected))
            }
            vi("Hà Nội", "Thủ đô của Việt Nam là gì?", "Thủ đô Việt Nam là gì?",
                "Thủ đô của nước Việt Nam là thành phố nào?", "Thành phố nào là thủ đô Việt Nam?",
                "Jovi ơi, cho mình hỏi thủ đô Việt Nam ở đâu vậy?", "Hà Nội là thủ đô của nước nào?",
                "Đâu là thủ đô Việt Nam?", Normalizer.normalize("Thủ đô Việt Nam", Normalizer.Form.NFD))
            en("Hanoi", "What is the capital of Vietnam?", "What’s Vietnam's capital?",
                "What country is Hanoi the capital of?")
            vi("Đông Nam Á", "Việt Nam thuộc châu lục nào?", "Việt Nam nằm ở châu nào?",
                "Nước Việt Nam nằm ở đâu?", "Việt Nam thuộc khu vực nào?")
            en("Asia", "Where is Vietnam?", "Which continent is Vietnam in?")
            vi("Campuchia", "Việt Nam giáp những nước nào?", "Việt Nam có biên giới trên đất liền với những nước nào?")
            vi("miền Bắc", "Hà Nội thuộc miền nào của Việt Nam?", "Hà Nội nằm ở đâu?",
                "Thành phố Hà Nội ở miền nào?", "Cho tôi biết Hà Nội thuộc vùng nào")
            en("northern Vietnam", "Where is Hanoi located?", "Which part of Vietnam is Hanoi in?")
            vi("2 tháng 9", "Ngày Quốc khánh Việt Nam là ngày nào?", "Quốc khánh nước ta là ngày mấy?",
                "Ai đọc bản Tuyên ngôn Độc lập của Việt Nam?", "Bác Hồ đọc Tuyên ngôn Độc lập Việt Nam năm nào?")
            vi("1954", "Chiến dịch Điện Biên Phủ kết thúc vào ngày nào?", "Chiến thắng Điện Biên Phủ năm nào?",
                "Chiến dịch Điện Biên Phủ kéo dài bao lâu?")
            vi("1010", "Vua nào dời đô về Thăng Long?", "Lý Thái Tổ dời đô ra Thăng Long vào năm nào?",
                "Ai đã chuyển đô từ Hoa Lư về Đại La?")
            vi("Nguyễn Du", "Ai là tác giả Truyện Kiều?", "Tác giả Truyện Kiều là ai?",
                "Ai viết Truyện Kiều?", "Truyện Kiều do ai sáng tác?", "Truyện Kiều là tác phẩm của ai?",
                "Nguyễn Du là ai?", "Nhà thơ Nguyễn Du là tác giả của tác phẩm nào?")
            en("Nguyễn Du", "Who wrote The Tale of Kieu?", "Who was Nguyen Du?")
            vi("lục bát", "Truyện Kiều có bao nhiêu câu thơ?", "Truyện Kiều viết bằng thể thơ gì?",
                "Đoạn trường tân thanh là gì?")
            vi("1765", "Tác giả Truyện Kiều sinh năm nào?", "Ông Nguyễn Du, tác giả Truyện Kiều, sinh năm nào?", "Nguyễn Du sinh năm bao nhiêu?",
                "Nhà thơ Nguyễn Du sinh ra khi nào?", "Ngày sinh của Nguyễn Du")
            en("1766", "When was Nguyen Du born?", "What year was Nguyen Du born?")
            vi("1820", "Nguyễn Du mất năm nào?", "Nhà thơ Nguyễn Du qua đời khi nào?")
            vi("Hà Tĩnh", "Nguyễn Du quê ở đâu?", "Quê của Nguyễn Du ở đâu?")
            vi("Mặt Trăng", "Trái Đất có bao nhiêu mặt trăng tự nhiên?", "Trái Đất có mấy vệ tinh tự nhiên?",
                "Vệ tinh tự nhiên của Trái Đất là gì?")
            vi("thứ ba", "Trái Đất là hành tinh thứ mấy tính từ Mặt Trời?", "Trái Đất thứ mấy trong Hệ Mặt Trời?")
            vi("365,25", "Trái Đất quay quanh Mặt Trời mất bao lâu?", "Trái Đất mất bao lâu để quay một vòng quanh Mặt Trời?")
            vi("8 hành tinh", "Hệ Mặt Trời có bao nhiêu hành tinh?", "Kể tên các hành tinh trong Hệ Mặt Trời",
                "Có mấy hành tinh trong Thái Dương Hệ?")
            vi("Sao Mộc", "Hành tinh nào lớn nhất trong Hệ Mặt Trời?", "Đâu là hành tinh lớn nhất Hệ Mặt Trời?")
            en("Moon", "How many moons does Earth have?", "How many natural satellites does the Earth have?")
            en("Jupiter", "What is the largest planet in the solar system?", "How many planets are in the solar system?")
            vi("H₂O", "Công thức hóa học của nước là gì?", "Nước có công thức phân tử là gì?")
            vi("0°C", "Nước đóng băng ở bao nhiêu độ C dưới áp suất khí quyển tiêu chuẩn?",
                "Nước đóng băng ở mấy độ?", "Nước cất đông đặc ở nhiệt độ nào?", "Bao nhiêu độ C thì nước đóng băng?",
                "Ở áp suất 1 atm, nước đóng băng ở bao nhiêu °C?")
            vi("100°C", "Nước sôi ở mấy độ?", "Nước tinh khiết sôi ở bao nhiêu độ C?",
                "Dưới áp suất tiêu chuẩn nước sôi ở nhiệt độ bao nhiêu?")
            en("212°F", "At what temperature does pure water boil?")
            en("32°F", "What temperature does water freeze at?")
            val expansions = mapOf("CPU" to "Central Processing Unit", "HTML" to "HyperText Markup Language",
                "CSS" to "Cascading Style Sheets", "HTTP" to "HyperText Transfer Protocol", "URL" to "Uniform Resource Locator",
                "API" to "Application Programming Interface")
            for ((short, expansion) in expansions) {
                vi(expansion, "Từ viết tắt $short là gì trong tiếng Anh?", "$short là gì?", "$short viết tắt của từ gì?",
                    "$short là viết tắt của cụm từ gì?", "Tên đầy đủ của $short là gì?", "$short dùng để làm gì?")
                en(expansion, "What is $short?", "What does $short stand for?")
            }
            vi("3,14159", "Số pi là gì?", "π bằng bao nhiêu?")
            vi("a² + b² = c²", "Định lý Pitago là gì?", "Phát biểu định lý Pi ta go")
            val shapes = mapOf("hình vuông" to ("a²" to "4 × a"), "hình chữ nhật" to ("a × b" to "2 × (a + b)"),
                "hình tròn" to ("π × r²" to "2 × π × r"), "tam giác" to ("a × h / 2" to "a + b + c"))
            for ((shape, formula) in shapes) {
                vi(formula.first, "Diện tích $shape", "Công thức tính diện tích $shape là gì?",
                    "Cách tính diện tích của $shape", "Diện tích $shape tính như thế nào?")
                vi(formula.second, "Chu vi $shape", "Công thức tính chu vi $shape là gì?",
                    "Cách tính chu vi của $shape", "Chu vi $shape tính như thế nào?")
            }
            vi("60 phút", "Một giờ có bao nhiêu phút?", "1 giờ bằng mấy phút?", "Có bao nhiêu phút trong một giờ?")
            vi("3.600", "1 giờ bằng bao nhiêu giây?")
            vi("60 giây", "Một phút có bao nhiêu giây?")
            vi("24 giờ", "1 ngày bằng mấy giờ?", "Một ngày có bao nhiêu tiếng?")
            vi("1.440", "Một ngày bằng bao nhiêu phút?")
            vi("1.000 mét", "Một kilomet bằng bao nhiêu mét?", "1 km bằng bao nhiêu m?", "Một cây số bằng mấy mét?")
            vi("100 xentimét", "Một mét có bao nhiêu cm?", "1m bằng mấy centimet?")
            vi("1.000 milimét", "Một mét bằng bao nhiêu mm?")
            vi("1.000 mililít", "Một lít bằng bao nhiêu ml?")
            vi("1.000 gam", "Một kilôgam bằng bao nhiêu gam?")
            en("60 minutes", "How many minutes are there in an hour?")
            en("1,000 metres", "How many meters are in one kilometer?")
            for (q in listOf("Thủ đô Việt Nam trước năm 1800 là gì?", "Thủ đô của Thái Lan là gì?", "Thủ đô của miền Nam Việt Nam là gì?",
                    "Thủ đô nước Việt Nam Cộng hòa ở đâu?", "Hà Nội có phải thủ đô Lào không?", "Hà Nội và Huế thuộc miền nào?",
                    "Thành phố đó thuộc miền nào?", "Ông ấy sinh năm nào?", "Tác giả đó tên gì?", "Ai viết Lục Vân Tiên?",
                    "Nguyễn Dữ sinh năm nào?", "NGUYỄN DỮ MẤT NĂM NÀO?", "Nguyễn Dư là ai?", "Nguyễn Đu là ai?", "Nguyễn Du sinh ở đâu?", "Ông Nguyễn Du, tác giả Chí Phèo, sinh năm nào?",
                    "Thời tiết Hà Nội hôm nay", "Thủ đô Việt Nam là gì? Tắt đèn pin", "1 km bằng bao nhiêu mét vuông?",
                    "21 giờ có bao nhiêu phút?", "2 giờ bằng mấy phút?", "1,1 giờ có bao nhiêu phút?", "0.1 giờ có bao nhiêu phút?",
                    "Một giờ ba mươi phút bằng bao nhiêu phút?", "2 lít đổi ra bao nhiêu ml?", "Một ngày trên Sao Hỏa bằng mấy giờ?",
                    "CPU của tôi có bao nhiêu nhân?", "GPU là gì?", "So sánh CPU và GPU", "Viết API là gì trong tiếng Anh?",
                    "Nước đóng băng ở bao nhiêu độ C tại áp suất 2 atm?", "Nước biển đóng băng ở mấy độ?",
                    "Nước sôi ở mấy độ trên núi?", "Nhiệt độ sôi của nước", "What is the boiling point of water?",
                    "How many moons does Mars have?", "How many planets are in the galaxy?", "What is the capital of France?",
                    "Nước KHÔNG sôi ở bao nhiêu độ?", "Tại sao nước sôi?", "Trái Đất có bao nhiêu vệ tinh nhân tạo?",
                    "Diện tích hình vuông cạnh 4 là gì?", "Chu vi hình tam giác đều", "Tính diện tích hình tròn bán kính 2",
                    "Tìm kiếm thủ đô Việt Nam là gì", "Mở ứng dụng CPU", "Gửi tin nhắn cho mẹ Hà Nội ở đâu?",
                    "Dịch câu Thủ đô Việt Nam là gì?", "Translate What is the capital of Vietnam", "OTP của tôi 123456 Hà Nội ở đâu?",
                    "Hà Nội ở đâu? email x@y.vn", "Nước sôi ở đâu?\nCPU là gì?", "1@ x", "", "A".repeat(181))) {
                add(arrayOf(q, true, null))
            }
        }
    }
}

class OfflineFollowUpTest {
    @Test fun onlyReferencesToThePreviousClaimCarryOver() {
        val capital = OfflineKnowledge.answer("Thủ đô Việt Nam là gì?", true)!!
        assertFalse(SensitiveData.privateAnswer(capital))
        assertFalse(SensitiveData.protectedContent(capital))
        val region = OfflineKnowledge.followUp("Thành phố đó thuộc miền nào?", capital, true)!!
        assertTrue("miền Bắc" in region)
        assertTrue("northern Vietnam" in OfflineKnowledge.followUp("Where is it?", capital, false)!!)
        assertNull(OfflineKnowledge.followUp("Ông ấy sinh năm nào?", capital, true))
        assertNull(OfflineKnowledge.followUp("Thành phố đó thuộc miền nào?", "Hà Nội.", true))
        assertNull(OfflineKnowledge.followUp("Thành phố đó thuộc miền nào?", capital + " OTP 123456", true))
        val author = OfflineKnowledge.answer("Ai là tác giả Truyện Kiều?", true)!!
        assertFalse(SensitiveData.privateAnswer(author))
        assertFalse(SensitiveData.protectedContent(author))
        val birth = OfflineKnowledge.followUp("Ông ấy sinh năm nào?", author, true)!!
        assertTrue("1765" in birth && "1766" in birth)
        assertTrue("1820" in OfflineKnowledge.followUp("Ông mất năm nào?", birth, true)!!)
        assertNull(OfflineKnowledge.followUp("Thành phố đó thuộc miền nào?", author, true))
    }

    @Test fun missingEvidenceIsNotForecastOrGeneralChat() {
        for (q in listOf("Nguyễn Dữ sinh năm nào?", "Thủ đô của nước Zorbia là gì?", "Ông A sinh năm nào?",
                "Nước sôi ở bao nhiêu độ trên đỉnh Everest?", "Ai là tác giả tác phẩm X?")) {
            assertNull(OfflineKnowledge.answer(q, true))
            val result = OfflineKnowledge.insufficient(q, true)!!
            assertTrue("chưa có đủ" in result)
            assertFalse(OfflineKnowledge.isGrounded(result))
        }
        for (q in listOf("Dự báo mưa ở Huế ngày mai", "Viết bài thơ về Hà Nội", "Gọi cho mẹ", "Thủ đô là gì?")) {
            assertNull(OfflineKnowledge.insufficient(q, true))
        }
    }
}

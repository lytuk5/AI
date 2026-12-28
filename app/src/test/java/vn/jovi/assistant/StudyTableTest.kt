package vn.jovi.assistant

import java.io.InputStream
import org.junit.Assert.*
import org.junit.Test

class StudyTableTest {
    private fun read(text: String, mime: String = "text/csv", vi: Boolean = false) =
        StudyReader.readText(text.byteInputStream(), mime, vi)

    @Test fun aliasesGiveTheSameSearchableRows() {
        val source = "Name,City\r\nMai,Da Nang\r\nSon,Ha Noi\r\n"
        val result = read(source)
        assertEquals("Row 1 · Name: Mai | City: Da Nang\nRow 2 · Name: Son | City: Ha Noi", result.text)
        assertEquals(result, read(source, "text/comma-separated-values"))
        assertFalse(result.truncated)
        assertTrue(StudyText.answer(result.text, "Mai city").startsWith("“Row 1 · Name: Mai | City: Da Nang"))
    }

    @Test fun handlesQuotedCommasLineBreaksAndEscapes() {
        val result = read("Name,Notes\r\n\"Đỗ, An\",\"He said \"\"hello\"\"\r\nat noon\"\rBình,OK")
        assertEquals("Row 1 · Name: Đỗ, An | Notes: He said \"hello\" at noon\nRow 2 · Name: Bình | Notes: OK", result.text)
    }

    @Test fun tsvPreservesEdgeBlanksAndEmbeddedTabs() {
        val text = "\tTên\tGhi chú\t\n\tMai\t\"Hà\tNội\"\t"
        assertEquals("Dòng 1 · Cột 1: (trống) | Tên: Mai | Ghi chú: Hà\tNội | Cột 4: (trống)",
            read(text, "text/tab-separated-values", true).text)
    }

    @Test fun windowsSpreadsheetExports() {
        val data = "Họ tên;Điểm\r\nThu;8,5\r\n"
        for (directive in listOf("", "sep=;\r\n")) {
            for (charset in listOf(Charsets.UTF_8, Charsets.UTF_16BE, Charsets.UTF_16LE)) {
                val bytes = ("\uFEFF" + directive + data).toByteArray(charset)
                assertEquals("Dòng 1 · Họ tên: Thu | Điểm: 8,5",
                    StudyReader.decodeText(bytes, "text/csv", true).text)
            }
        }
    }

    @Test fun formulaIsOnlySourceText() {
        assertEquals("Row 1 · Name: Thanh | Price: =1+2", read("Name,Price\nThanh,=1+2").text)
    }

    @Test fun numbersAndUnknownNamesAreDataWhenHeadersAreUncertain() {
        val noHeader = "Mai,Huế\nAnh,Hà Nội"
        assertEquals("Row 1 · Column 1: Mai | Column 2: Huế\nRow 2 · Column 1: Anh | Column 2: Hà Nội",
            read(noHeader).text)
        assertTrue(read("Mai,999\nAnh,900").text.contains("Column 2: 999"))
        assertTrue(read("Mai,123").text.endsWith("Column 2: 123"))
        assertEquals("", read("\r\n\r\n").text)
    }

    @Test fun duplicateHeadingsAndEmptyFieldsAreExplicit() {
        assertEquals("Row 1 · Name: Lan | Price (2): (empty) | Price (3): 120",
            read("Name,Price,Price\nLan,,120").text)
    }

    @Test fun malformedRowsFailInsteadOfMixingColumns() {
        for (bad in listOf("A,B\n1", "A,B\n1,2,3", "A,B\n1,\"missing", "A,B\n1,\"v\"junk",
            "A,B\n1,z\"z", "A,B\n1,\u0000")) {
            assertThrows(IllegalArgumentException::class.java) { read(bad) }
        }
    }

    @Test fun excessiveColumnsAreRejected() {
        assertThrows(StudyLimit::class.java) { read(",".repeat(256)) }
        assertTrue(read(",".repeat(255)).text.contains("Column 256: (empty)"))
    }

    @Test fun oversizedFilesAreRejectedEvenAfterTheStoredPrefix() {
        val oversized = object : InputStream() {
            override fun read() = error("Expected buffered read")
            override fun read(b: ByteArray, off: Int, len: Int) = len
        }
        assertThrows(StudyLimit::class.java) { StudyReader.readText(oversized, "text/csv", false) }
    }

    @Test fun truncatingAnOpenQuotedRecordPreservesOnlyCompleteRows() {
        val source = "Name,Notes\nJovi,Done\nThanh,\"" + "🐳".repeat(31_000) + "\""
        val result = read(source)
        assertTrue(result.truncated)
        assertEquals("Row 1 · Name: Jovi | Notes: Done", result.text)
    }

    @Test fun repeatedLabelsCannotInflateTheOutputPastTheLimit() {
        val rows = read("Name,Score\n" + "Ngân,9\n".repeat(7_000))
        assertTrue(rows.truncated)
        assertTrue(rows.text.length <= StudyText.LIMIT)
        assertTrue(rows.text.endsWith("Name: Ngân | Score: 9"))
    }

    @Test fun normalTextIsNotInterpretedAsSpreadsheetData() {
        for (type in listOf("text/plain", "text/markdown", "text/x-markdown")) {
            val original = "Name,Score\nA,3\nB,5"
            assertEquals(original, read(original, type).text)
        }
    }

    @Test fun cancellationIsPropagated() {
        Thread.currentThread().interrupt()
        try {
            assertThrows(InterruptedException::class.java) { read("Name,City\nMai,Huế") }
        } finally {
            Thread.interrupted()
        }
    }
}

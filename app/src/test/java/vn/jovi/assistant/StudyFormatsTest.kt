package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class StudyFormatsTest {
    @Test fun onlyPlainTextVariantsAreDecoded() {
        for (type in listOf("text/plain", "text/csv", "text/comma-separated-values", "text/tab-separated-values", "text/markdown", "text/x-markdown")) {
            assertTrue(StudyReader.isText(type))
            assertTrue(type in StudyReader.inputTypes)
        }
        for (type in listOf(null, "text/html", "application/zip", StudyReader.PPTX)) {
            assertFalse(StudyReader.isText(type))
        }
    }

    @Test fun acceptsOnlyLocalNumberedSlideParts() {
        assertEquals("ppt/slides/slide2.xml", StudyReader.slidePart("slides/slide2.xml"))
        assertEquals("ppt/slides/slide10.xml", StudyReader.slidePart("/ppt/slides/slide10.xml"))
        for (path in listOf("../slides/slide1.xml", "file://slides/slide1.xml", "/slides/slide1.xml", "ppt/slides/slide1.xml",
                "https://bad.example/slide1.xml", "slides/slide1.xml#x", "notesSlides/notesSlide1.xml",
                "slides/slide1.xml/../../data", "slides\\slide1.xml", "slides/slide1xml")) {
            assertThrows(IllegalArgumentException::class.java) { StudyReader.slidePart(path) }
        }
    }

    @Test fun scanRankingFavoursRealWordsOverVerticalFragments() {
        assertEquals(0, StudyReader.legibility("T\nr\nư\nờ\nn\ng"))
        assertTrue(StudyReader.legibility("Đại học Nguyễn Tất Thành năm 2026") >
            StudyReader.legibility("! . : # %"))
        assertEquals(18, StudyReader.legibility("X".repeat(60000)))
    }
}

package vn.jovi.assistant

import org.junit.Assert.*
import org.junit.Test

class Beta6RegressionTest {
    @Test fun readClockwiseAndJoinSplitLine() {
        val data=listOf(ScanLayout.Line("Room 105",80,110,60,200,90f),
            ScanLayout.Line("Title",240,60,65,110,90f),ScanLayout.Line("Monday",78,320,57,180,91f))
        assertEquals("Title\nRoom 105 Monday",ScanLayout.readingOrder("bad",data))
        assertEquals("original",ScanLayout.readingOrder("original",data.map {it.copy(angle=0f)}))
        assertEquals("original",ScanLayout.readingOrder("original",data+data[0].copy(angle=180f)))
        assertEquals("original",ScanLayout.readingOrder("original",data+data[0].copy(angle=Float.NaN)))
    }
    @Test fun otherAnglesAndColumns() {
        val data=listOf(ScanLayout.Line("A",30,170,25,110,-90f), ScanLayout.Line("B",90,150,20,110,-90f))
        assertEquals("A\nB",ScanLayout.readingOrder("bad",data.reversed()))
        assertEquals("A\nB",ScanLayout.readingOrder("bad",data.map{it.copy(angle=-180f,height=20)}))
        assertEquals("unchanged",ScanLayout.readingOrder("unchanged",data+data[1].copy(y=910)))
    }
    @Test fun retainNegatedAndTentativeChanges() {
        for (phrase in listOf("Đừng có hủy cuộc họp","Không nên đổi lịch họp","Nếu đổi lịch họp sang 9h","Chưa hủy họp","Đổi giờ họp sang 9h được không?","Đổi 100 đô","Đổi sang 100 trang")) {
            val result = ConversationDigest.summarize("Họp lúc 8h\n$phrase")
            assertTrue(phrase,result.highlights.contains("Họp lúc 8h"))
        }
    }
    @Test fun ambiguousMeetingsAndClock() {
        val result=ConversationDigest.summarize("Họp khoa lúc 8h\nHọp nhóm lúc 9h\nĐổi sang 10h")
        assertEquals(3,result.highlights.size)
        assertEquals(listOf("Đổi sang 10h"),ConversationDigest.summarize("Họp lúc 8h\nĐổi sang 10h").highlights)
    }

    @Test fun commonNounsAndTentativeQuestions() {
        val r=ConversationDigest.summarize("Mai: Mình sẽ gửi tài liệu.\nLan: Liệu đổi giờ họp được không?")
        assertEquals(listOf("Mai: Mình sẽ gửi tài liệu."),r.followUps)
        assertEquals(1,r.questions.size)
    }
}

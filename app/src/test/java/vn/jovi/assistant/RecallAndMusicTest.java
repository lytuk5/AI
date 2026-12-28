package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;
import static vn.jovi.assistant.MusicMemory.Mode.*;
import java.util.List;

public class RecallAndMusicTest {
    @Test public void explicitPreferenceOnly() {
        for (String s:List.of("Nhớ mình thích nhạc jazz","Ghi nhớ tôi thích nghe nhạc jazz nhé","remember i like jazz music")){
            var req=MusicMemory.parse(s);
            assertEquals(SAVE,req.mode());
            assertEquals("tìm video nhạc jazz trên YouTube", req.genre().query());
            assertFalse(IntentSuggestion.allowed(s));
        }
        for (String s:List.of("Nhắn An ghi nhớ tôi thích nhạc jazz", "Đừng ghi nhớ tôi thích nhạc jazz", "Nhớ mình thích nhạc jazz rồi gọi An", "Remember I like OTP 123456", "Ghi chú mình thích nhạc jazz","nhac yeu thich")){
            var r=MusicMemory.parse(s);
            assertTrue(s,r==null || r.mode()==INVALID);
        }
        assertEquals(PLAY,MusicMemory.parse("Bật nhạc yêu thích").mode());
        assertEquals(ERASE,MusicMemory.parse("quên nhạc yêu thích").mode());
        assertEquals(READ,MusicMemory.parse("Mình thích nhạc gì?").mode());
        for (var g:MusicMemory.Genre.values()){
            assertTrue(YouTubeSearch.recognizes(g.query()));
            assertFalse(YouTubeSearch.unsafe(g.query()));
            assertNull(YouTubeSearch.searchAndPlay(g.query()));
        }
    }
    @Test public void lookupNeverExecutesTextOrUsesAWeakPartialMatch() {
        var rows=List.of(new Turn("Hà Nội ở đâu?", "Thủ đô", 100,"Jovi"),
                new Turn("Đà Nẵng", "khác Hà Nội",200,"Jovi"));
        assertEquals(0,Recall.best(Recall.query("Tìm trong lịch sử về Hà Nội"),rows));
        assertEquals(-1,Recall.best("Ha Tinh",rows));
        assertEquals(1,Recall.best(Recall.query("Đọc lại câu trả lời gần nhất"),rows));
        assertEquals("",Recall.query("Tìm trong lịch sử về OTP 883456"));
        assertNull(Recall.query("Nhắn An tìm trong lịch sử về Hà Nội"));
        assertFalse(IntentSuggestion.allowed("Search my history for Hanoi"));
    }
    @Test public void onlyLastTwoDistinctSafeTopicsCanBeRecalled() {
        var d=new ShortDialogue();
        d.resolve("pin",0);
        assertEquals("âm lượng hiện tại",d.resolve("what about volume",100));
        assertTrue(DeviceInput.isBattery(d.resolve("quay lại câu trước",200)));
        assertEquals("âm lượng hiện tại",d.resolve("repeat previous question",300));
        assertNull(d.resolve("quay lại câu trước",90000));
        d.resolve("pin",91000);
        d.resolve("mấy giờ rồi",92000);
        d.resolve("Gọi Nam",93000);
        assertNull(d.resolve("repeat previous topic",94000));
        d.resolve("pin",95000);
        d.resolve("mấy giờ rồi",96000);
        d.clear();
        assertNull(d.resolve("quay lại câu trước",97000));
    }
}

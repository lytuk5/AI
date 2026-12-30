package vn.jovi.assistant;
import org.junit.Test;
import static org.junit.Assert.*;
public class ApprovalPunctuationTest {
    @Test public void questionFormsNeverGrantPermission() {
        for (String q : new String[]{"?", "？", "؟", "⁇", "⁈", "⁉", "?!", " ? "}) {
            for (String term : new String[]{"xác nhận","đồng ý","yes","confirm","do it","đúng rồi","thực hiện"})
                assertFalse(term+q,CommandSession.Confirmation.accepts(term+q));
            assertFalse(Communication.confirmsAnswer(true,"Gửi đi"+q));
            assertFalse(Communication.confirmsAnswer(false,"Gọi đi"+q));
            assertFalse(Communication.confirmsSms(Communication.approval("Gửi SMS"+q)));
            assertFalse(MessageDraft.confirmsDraft(Communication.approval("Mở bản nháp"+q)));
        }
        assertTrue(Communication.confirmsAnswer(true,"Gửi đi"));
        assertTrue(CommandSession.Confirmation.accepts("Xác nhận"));
    }
}
package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class CallInputTest {
    @Test public void answersAndRejectsOnlySpecificCommands() {
        assertEquals(CallInput.Action.ANSWER, CallInput.parse("Jovi Jovi, trả lời cuộc gọi!").action());
        assertEquals(CallInput.Action.ANSWER, CallInput.parse("Nghe máy").action());
        assertEquals(CallInput.Action.REJECT, CallInput.parse("Từ chối cuộc gọi đến").action());
        assertEquals(CallInput.Action.REJECT, CallInput.parse("Decline the call").action());
        assertNull(CallInput.parse("Trả lời tin nhắn Nghe máy"));
        assertNull(CallInput.parse("đừng nghe máy"));
        assertNull(CallInput.parse("Why did you reject the call?"));
        assertNull(CallInput.parse("Gọi cho Mai"));
        assertNull(CallInput.parse("Answer my question"));
    }

    @Test public void completeSpokenAndFormattedNumbers() {
        assertEquals(new CallInput(CallInput.Action.BLOCK, "0901234567"),
                CallInput.parse("Chặn cuộc gọi từ số không chín không một hai ba bốn năm sáu bảy"));
        assertEquals(new CallInput(CallInput.Action.UNBLOCK, "+84901234567"),
                CallInput.parse("Bỏ chặn số +84 901 234 567"));
        assertEquals(new CallInput(CallInput.Action.BLOCK, "+12025550100"),
                CallInput.parse("block calls from +1 (202) 555-0100"));
        assertEquals(new CallInput(CallInput.Action.UNBLOCK, "2025550100"),
                CallInput.parse("unblock number two zero two five five five zero one zero zero"));
    }

    @Test public void refusesPartialAmbiguousAndWildcardRequests() {
        for (String arg : new String[]{"", "tất cả", "+84", "113", "*123456789#", "0901234567 hoặc 2",
                "0901234567,123", "0901****00", "001+456789", "0123456789123456", "Mai"}) {
            assertEquals(arg, "", CallInput.parse("Chặn số " + arg).number());
        }
        assertEquals("", CallInput.parse("Bỏ chặn").number());
        assertEquals("", CallInput.parse("Chặn cuộc gọi").number());
        assertEquals("", CallInput.numeric(null));
        assertEquals("", CallInput.numeric("hidden"));
        assertEquals("", CallInput.numeric("tel:5551234567;ext=888"));
    }
}

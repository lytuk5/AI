package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class ScreenSummaryTest {
    @Test public void summaryRequiresScreenReadingAndAnExplicitRequest() {
        for (var phrase : new String[]{"Jovi, tóm tắt bài viết đang đọc!", "Tóm tắt màn hình",
                "tom tat noi dung tren man hinh", "Summarize this page", "summarise the screen"}) {
            var command = ScreenInput.parse(phrase);
            assertEquals(ScreenInput.Action.SUMMARY, command.action());
            assertTrue(command.readOnly());
        }
        assertTrue(ScreenInput.parse("Đọc màn hình").readOnly());
        assertFalse(ScreenInput.parse("Bấm Tóm tắt").readOnly());
        assertNull(ScreenInput.parse("Đừng tóm tắt trang này"));
        assertNull(ScreenInput.parse("Tóm tắt bài viết rồi gửi đi"));
        assertNull(ScreenInput.parse("Summarize my messages"));
    }

    @Test public void extractsVisibleVietnameseWithoutDuplicatesOrMenuLabels() {
        var page = new ScreenSummary();
        String first = "Không gian xanh giúp thành phố giảm nhiệt độ mùa hè.";
        String second = "Thành phố sẽ mở thêm nhiều công viên trong năm tới.";
        page.add("Menu");
        page.add("Đăng ký để đọc nhiều nội dung hơn.");
        page.add(first + " " + second);
        page.add(first);
        assertEquals(first + "\n" + second, page.extract(true));
    }

    @Test public void prioritizesRepeatedTopicsAndPreservesSourceOrder() {
        var page = new ScreenSummary();
        String a = "Local growers are investing in coffee production.";
        String b = "Coffee farmers use less water during the dry season.";
        String c = "Local farmers harvest coffee in late autumn.";
        page.add(a);
        page.add("A new concert venue opened yesterday evening.");
        page.add(b);
        page.add(c);
        assertEquals(a + "\n" + b + "\n" + c, page.extract(false));
    }

    @Test public void excludesSensitiveDataEvenAcrossNodesAndAfterTheExcerpt() {
        var page = new ScreenSummary();
        page.add("The solar panels produce enough electricity for this building.");
        page.add("Mã xác");
        page.add("thực");
        assertEquals("", page.extract(true));
        var second = new ScreenSummary();
        second.add("Here are the latest updates about the community project.");
        second.add("OTP 123456");
        assertEquals("", second.extract(false));
    }

    @Test public void failsClosedOnOverflowAndAvoidsTruncatedSentences() {
        var page = new ScreenSummary();
        page.add("This is a long article that has been cut short…");
        page.add("A short label");
        assertEquals("", page.extract(false));
        page.add("Here are the latest updates about the community project.");
        assertFalse(page.add("a".repeat(8192)));
        assertEquals("", page.extract(false));
    }
}

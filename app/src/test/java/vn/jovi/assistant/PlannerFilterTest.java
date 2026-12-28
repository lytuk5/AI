package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlannerFilterTest {
    @Test public void vietnameseAccentsCaseAndWhitespaceAreOptional() {
        var filter = new PlannerFilter(" dien   thoai ", false);
        assertTrue(filter.matches("Mua ĐIỆN\nTHOẠI cho mẹ", false));
        assertTrue(filter.matches("Mua điện\u00a0thoại", true));
        assertTrue(new PlannerFilter("Đà Lạt", false).matches("Di Da Lat", false));
    }

    @Test public void queryIsLiteral() {
        assertFalse(new PlannerFilter(".*", false).matches("Đặt vé", false));
        assertTrue(new PlannerFilter("A+B", false).matches("Học A+B", true));
    }

    @Test public void pendingFilterCombinesWithSearch() {
        var filter = new PlannerFilter("bai tap", true);
        assertTrue(filter.matches("Nộp bài tập", false));
        assertFalse(filter.matches("Nộp bài tập", true));
        assertFalse(filter.matches("Đọc sách", false));
        assertTrue(new PlannerFilter("", false).matches("Đọc sách", true));
        assertFalse(new PlannerFilter("  ", true).matches("Đọc sách", true));
    }
}

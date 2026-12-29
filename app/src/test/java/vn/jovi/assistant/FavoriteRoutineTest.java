package vn.jovi.assistant;

import static org.junit.Assert.*;
import org.junit.Test;

public class FavoriteRoutineTest {
    @Test public void opensEditorOnlyOnExplicitRoutineRequest() {
        for (String s : new String[]{"Mở kịch bản yêu thích", "kich ban thuong dung", "Chế độ quen thuộc",
                "Xem kịch bản yêu thích của tôi", "Open my favourite routine", "Run favorite routine"})
            assertEquals(s, AutomationPlan.FAVORITE, AutomationPlan.select(s));
        for (String s : new String[]{"chạy luôn", "tin nhắn mở kịch bản yêu thích", "đừng mở kịch bản yêu thích",
                "mở kịch bản yêu thích rồi gọi mẹ", "favorite", "làm lại"})
            assertEquals(s, -1, AutomationPlan.select(s));
        assertEquals(AutomationPlan.CUSTOM, AutomationPlan.select("Mở kịch bản"));
    }

    @Test public void onlyAnActualTemplateCanBePinned() {
        for (int i = 0; i <= AutomationPlan.CUSTOM; i++) assertEquals(i, AutomationPlan.favorite(i));
        for (Object id : new Object[]{-1, -5, AutomationPlan.FAVORITE, 9, null, 1L, "4", "address", false})
            assertEquals(-1, AutomationPlan.favorite(id));
    }
}

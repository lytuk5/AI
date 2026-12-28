package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;
import static vn.jovi.assistant.DeviceInput.Kind.*;

public class AutomationTest {
    @org.junit.Test public void openTemplateWithoutExecutingIt() {
        org.junit.Assert.assertEquals(0, AutomationPlan.select("Bắt đầu học"));
        org.junit.Assert.assertEquals(1, AutomationPlan.select("Đi làm thôi"));
        org.junit.Assert.assertEquals(2, AutomationPlan.select("Tập thể dục"));
        org.junit.Assert.assertEquals(3, AutomationPlan.select("Giải trí"));
        org.junit.Assert.assertEquals(4, AutomationPlan.select("driving mode"));
        org.junit.Assert.assertEquals(-1, AutomationPlan.select("đừng bắt đầu học"));
        org.junit.Assert.assertNotNull(WorkspaceRequest.parse("Tóm tắt lịch hôm nay"));
    }
    @Test public void neverInterpretsBedtimeOrNegationAsAutomation() {
        for (String phrase : new String[]{"đi ngủ", "bedtime routine", "đừng chạy kịch bản học",
                "call study mode", "mở chế độ học rồi gọi Nam", null})
            assertEquals(-1, AutomationPlan.select(phrase));
        assertEquals(0, AutomationPlan.select("Jovi, chạy kịch bản học tập"));
        assertEquals(1, AutomationPlan.select("chế độ ra ngoài"));
        assertEquals(2, AutomationPlan.select("start workout routine"));
        assertEquals(3, AutomationPlan.select("entertainment mode"));
        assertEquals(4, AutomationPlan.select("bật chế độ lái xe"));
        assertEquals(5, AutomationPlan.select("tự động hóa"));
        assertTrue(AutomationPlan.defaults(5).empty());
        for (int i = 0; i < 5; i++) assertFalse(AutomationPlan.defaults(i).empty());
    }

    @Test public void keepsAccentsButRejectsPrivateAndCompoundRoutes() {
        assertEquals("chợ bến thành", DeviceInput.parse("Chỉ đường đến Chợ Bến Thành!").destination());
        assertEquals(DIRECTIONS, DeviceInput.parse("Navigate to District 3").kind());
        for (String phrase : new String[]{"directions to my home", "drive to OTP 123456",
                "chỉ đường đến trường rồi gọi Nam", "navigate to https://example.org",
                "navigate to park&destination=city"})
            assertEquals(INVALID_DESTINATION, DeviceInput.parse(phrase).kind());
        assertNull(DeviceInput.parse("do not navigate to park"));
    }

    @Test public void recognizesOnlyCompleteCommands() {
        assertEquals(PAUSE, DeviceInput.parse("tạm dừng nhạc").kind());
        assertEquals(PLAY, DeviceInput.parse("resume music").kind());
        assertEquals(NEXT, DeviceInput.parse("bài tiếp theo").kind());
        assertEquals(PREVIOUS, DeviceInput.parse("previous track").kind());
        assertEquals(BRIGHTNESS_UP, DeviceInput.parse("tăng độ sáng").kind());
        assertEquals(BRIGHTNESS_DOWN, DeviceInput.parse("decrease brightness").kind());
        assertEquals(new DeviceInput(BRIGHTNESS_SET, 50), DeviceInput.parse("độ sáng năm mươi phần trăm"));
        assertEquals(INVALID_BRIGHTNESS, DeviceInput.parse("brightness 4%").kind());
        assertEquals(INVALID_BRIGHTNESS, DeviceInput.parse("brightness 110%").kind());
        assertNull(DeviceInput.parse("pause music and call"));
        assertNull(DeviceInput.parse("đừng chỉnh độ sáng 80%"));
    }

    @Test public void savedPlansRoundTripAndCannotPersistDestinations() {
        for (int index = 0; index <= AutomationPlan.CUSTOM; index++) {
            var plan = AutomationPlan.defaults(index);
            assertEquals(plan, AutomationPlan.restore(index, plan.encode()));
            assertEquals(5, plan.encode().split(",").length);
        }
        var custom = new AutomationPlan(true, 100, 5, 4, true);
        assertEquals(custom, AutomationPlan.restore(0, custom.encode()));
    }

    @Test public void corruptPreferencesNeverEnableUnreviewedSteps() {
        for (String malformed : new String[]{null, "", "true,101,60,2,false", "no,50,50,1,true",
                "true,5,4,2,false", "true,5,40,8,false", "true,5,40,2,false,",
                "true,0,50,4,!true", "true,5,40,2,true,Chợ Bến Thành"}) {
            assertEquals(AutomationPlan.defaults(5), AutomationPlan.restore(5, malformed));
        }
    }
}

package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static vn.jovi.assistant.DeviceInput.Kind.*;

public class DeviceInputTest {
    @Test public void readsBatteryInEitherLanguage() {
        assertEquals(BATTERY, DeviceInput.parse("Jovi Jovi, Pin còn bao nhiêu phần trăm?").kind());
        assertEquals(BATTERY, DeviceInput.parse("kiem tra pin").kind());
        assertEquals(BATTERY, DeviceInput.parse("What's my battery level?").kind());
    }

    @Test public void keepsFlashlightCommandsSeparateFromBatteryAndAppNames() {
        assertEquals(TORCH_ON, DeviceInput.parse("Mở đèn pin").kind());
        assertEquals(TORCH_OFF, DeviceInput.parse("Tắt đèn pin!").kind());
        assertEquals(TORCH_OFF, DeviceInput.parse("Please turn off the flashlight").kind());
        assertNull(DeviceInput.parse("Mở ứng dụng Đèn Pin"));
    }

    @Test public void changesOnlyMediaVolume() {
        assertEquals(VOLUME_UP, DeviceInput.parse("tăng âm lượng").kind());
        assertEquals(VOLUME_DOWN, DeviceInput.parse("decrease media volume").kind());
        assertEquals(VOLUME_READ, DeviceInput.parse("âm lượng bao nhiêu phần trăm?").kind());
        assertEquals(new DeviceInput(VOLUME_SET, 0), DeviceInput.parse("Đặt âm lượng 0%"));
        assertEquals(new DeviceInput(VOLUME_SET, 55), DeviceInput.parse("Set media volume to 55 %"));
        assertEquals(new DeviceInput(VOLUME_SET, 50), DeviceInput.parse("âm lượng năm mươi phần trăm"));
        assertEquals(new DeviceInput(VOLUME_SET, 100), DeviceInput.parse("set volume to one hundred percent"));
        assertEquals(INVALID_VOLUME, DeviceInput.parse("đặt âm lượng 101%").kind());
        assertNull(DeviceInput.parse("set ringer volume to 0%"));
        assertNull(DeviceInput.parse("đặt âm lượng -1%"));
    }

    @Test public void shortRadioCommandsOpenSettings() {
        assertEquals(WIFI_SETTINGS, DeviceInput.parse("Mở cài đặt Wi-Fi").kind());
        assertEquals(WIFI_SETTINGS, DeviceInput.parse("tắt wifi").kind());
        assertEquals(WIFI_SETTINGS, DeviceInput.parse("open Wi‑Fi settings").kind());
        assertEquals(BLUETOOTH_SETTINGS, DeviceInput.parse("bật Bluetooth").kind());
        assertEquals(BLUETOOTH_SETTINGS, DeviceInput.parse("Turn off Bluetooth").kind());
    }

    @Test public void ignoresOtherCommandsAndUnsafePartialMatches() {
        for (String phrase : new String[]{null, "", "ngân hàng", "mở Zalo", "gửi tin nhắn bật đèn pin",
                "đừng tăng âm lượng", "bật đèn pin rồi gọi Nam", "nhập bật bluetooth",
                "không bật đèn pin", "do not turn off WiFi", "What is a battery?",
                "what is my PIN", "set volume to 40% then call", "bấm Wi-Fi", "mở ứng dụng Bluetooth"}) {
            assertNull(phrase, DeviceInput.parse(phrase));
        }
    }
}

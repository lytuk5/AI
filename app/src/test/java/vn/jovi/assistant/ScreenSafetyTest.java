package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public final class ScreenSafetyTest {
    @Test public void confirmationIsBoundToWindowAppAndTime() {
        var window = new ScreenSafety.Window(3, "example.app", 100);
        assertTrue(window.matches(3, 3, "example.app", 60_099));
        assertFalse(window.matches(3, 3, "example.app", 60_100));
        assertFalse(window.matches(3, 3, "example.app", 99));
        assertFalse(window.matches(4, 3, "example.app", 150));
        assertFalse(window.matches(3, 4, "example.app", 150));
        assertFalse(window.matches(3, 3, "example.other", 150));
    }

    @Test public void recognizesSecretsInLabelsDescriptionsAndFieldNames() {
        for (String text : new String[]{"Mật khẩu", "ma xac minh", "Mã OTP", "ngân hàng",
                "MÃ BẢO MẬT", "passwordInput", "otpField", "creditCardNumber",
                "Số tài khoản", "Mã của bạn là 123456", "4111 1111 1111 1111", "O\u200bTP",
                "One-time password", "Verification code", "Vietcombank", "MB Bank", "Techcombank"}) {
            assertTrue(text, ScreenSafety.sensitiveText(text));
        }
        assertFalse(ScreenSafety.sensitiveText("Tìm cà phê 2026"));
        assertFalse(ScreenSafety.sensitiveText(null));
    }

    @Test public void rejectsAccountAndPermissionActionsEvenWhenObscured() {
        for (String text : new String[]{"Đăng nhập", "Log in", "SignOut", "Add account", "OK",
                "Đồng ý", "Cấp quyền", "grantPermissions", "S\u200bend", "thanh.toán", "ＳＥＮＤ"}) {
            assertTrue(text, ScreenSafety.restrictedClick(text));
        }
    }

    @Test public void requiresTheOriginalWindowAndPackage() {
        assertTrue(ScreenSafety.sameWindow(12, "video.app", 12, "video.app"));
        assertFalse(ScreenSafety.sameWindow(12, "video.app", 13, "video.app"));
        assertFalse(ScreenSafety.sameWindow(12, "video.app", 12, "other.app"));
        assertFalse(ScreenSafety.sameWindow(-1, "video.app", -1, "video.app"));
        assertFalse(ScreenSafety.sameWindow(12, null, 12, null));
        assertFalse(ScreenSafety.sameWindow(12, "", 12, ""));
    }

    @Test public void requiresManualConfirmationForCallsAndReplies() {
        for (String text : new String[]{"Gọi", "Gọi cho Mai", "GỌI VIDEO", "Quay số", "Call now",
                "Dial", "Redial", "Reply", "Trả lời", "Gửi đi", "Gửi", "Send message", "Mua ngay",
                "Thanh toán", "Delete", "Xác nhận", "Chuyển tiền", "SeNd", "cALL"}) {
            assertTrue(text, ScreenSafety.restrictedClick(text));
        }
    }

    @Test public void checksSecondaryLabelsAndResourceIds() {
        assertTrue(ScreenSafety.restrictedNode("Mai", "Gọi", null));
        assertTrue(ScreenSafety.restrictedNode("Send", "Mai", null));
        for (String id : new String[]{"sendButton", "btnSend", "confirmCall", "dial_button", "SMSReplyButton",
                "SEND_MESSAGE", "sendMessageButton", "callButton", "voiceCall", "videoCallAction",
                "btnXacNhanThanhToan", "btnGoi", "buttonGuiTinNhan"}) {
            assertTrue(id, ScreenSafety.restrictedNode("Mai", null, "example.chat:id/" + id));
        }
    }

    @Test public void keepsOrdinaryControlsAvailable() {
        for (String label : new String[]{"Tìm kiếm", "Search", "Tin nhắn", "Cuộc gọi", "Lịch sử cuộc gọi",
                "Calls", "Call history", "Messages", "Gợi ý", "Callback", "Sender", "Reschedule"}) {
            assertFalse(label, ScreenSafety.restrictedNode(label, null, "example.call.send:id/searchField"));
        }
        assertFalse(ScreenSafety.restrictedNode("Cuộc gọi", "Calls", "example.phone:id/callHistory"));
        assertFalse(ScreenSafety.restrictedNode(null, null, null));
    }
}

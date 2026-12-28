package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public final class PrivacyUpgradeTest {
    @Test public void dialerMustRemainTheOneReviewed() {
        assertTrue(Communication.sameDialer("phone.a", "phone.a"));
        assertFalse(Communication.sameDialer("phone.a", "phone.b"));
        assertFalse(Communication.sameDialer(null, null));
        assertFalse(Communication.sameDialer("", ""));
        assertFalse(Communication.sameDialer("phone.a", null));
    }

    @Test public void contactPermissionIsRequiredOnlyForResolvedNames() {
        assertFalse(Communication.contactAllowed(true, false));
        assertTrue(Communication.contactAllowed(true, true));
        assertTrue(Communication.contactAllowed(false, false));
    }

    @Test public void paymentBrandVariantsStayPrivate() {
        for (String label : new String[]{"Zalo Pay", "VN-PAY", "Shopee Pay", "ViettelMoney", "Smart OTP"}) {
            assertTrue(label, AppPolicy.financialName(label));
            assertTrue(label, MessagePrivacy.protectedText(label));
            assertTrue(label, ScreenSafety.sensitiveText(label));
        }
        assertFalse(AppPolicy.financialName("Zalo"));
        assertFalse(AppPolicy.financialName("Shopee"));
        assertFalse(AppPolicy.financialName("Viettel"));
    }

    @Test public void callButtonsCannotBypassCallConfirmation() {
        for (String id : new String[]{"btnAnswer", "hangUp", "rejectButton", "btnNgheMay", "unblock"}) {
            assertTrue(id, ScreenSafety.restrictedNode("Mai", null, "phone:id/" + id));
        }
        assertTrue(ScreenSafety.restrictedClick("Từ chối"));
        assertTrue(ScreenSafety.restrictedClick("Nhấc máy"));
        assertFalse(ScreenSafety.restrictedClick("Cuộc gọi nhỡ"));
    }
}

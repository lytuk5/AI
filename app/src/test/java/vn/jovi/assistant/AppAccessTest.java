package vn.jovi.assistant;

import org.junit.Test;

import static org.junit.Assert.*;

public class AppAccessTest {
    @Test public void sensitiveScopesRequireBothCurrentGrants() {
        assertFalse(AppAccess.granted(100, 100, 0));
        assertFalse(AppAccess.granted(200, 200, 100));
        assertFalse(AppAccess.granted(100, -100, 100));
        assertFalse(AppAccess.granted(0, 0, 0));
        assertTrue(AppAccess.granted(100, 100, 100));
        assertNotEquals(AppAccess.Scope.MESSAGES.key("a"), AppAccess.Scope.CONTROL.key("a"));
        assertNotEquals(AppAccess.Scope.SCREEN.key("a"), AppAccess.Scope.CONTROL.key("a"));
    }

    @Test public void knownFinancialNamesDoNotRequireLiteralEnglishBankWord() {
        for (String identifier : new String[]{"com.mbmobile", "com.vcb", "com.tpb.mb.gprsandroid",
                "com.vnpay.bidv", "com.mservice.momotransfer", "Ngân hàng số", "TPBank Mobile",
                "BIDV SmartBanking", "A C B - Ngân Hàng", "MYVIB", "com.mbmobile", "VCB Digibank",
                "Digi\u200BBank", "ＡＣＢ One", "Momo", "Viettel Money", "com.example.mobilebanking",
                "com.google.android.apps.walletnfcrel", "中国银行", "신한은행"}) {
            assertTrue(identifier, AppPolicy.financialName(identifier));
        }
    }

    @Test public void ordinaryApplicationsAreNotClassifiedAsFinancial() {
        for (String identifier : new String[]{"WhatsApp", "Máy tính", "Messenger", "com.zing.zalo",
                "com.android.deskclock", "com.android.contacts", "YouTube", "com.android.launcher3"}) {
            assertFalse(identifier, AppPolicy.financialName(identifier));
        }
    }

    @Test public void firstLaunchKeepsOldExclusionsAndAllowsExistingApps() {
        assertEquals(100L, AppAccess.decision(100, 0, true, false));
        assertEquals(-100L, AppAccess.decision(100, 0, true, true));
        assertEquals(0L, AppAccess.decision(0, 0, true, false));
    }

    @Test public void pendingAppOrReinstallNeedsFreshConsent() {
        assertEquals(0L, AppAccess.decision(200, 0, false, false));
        assertEquals(0L, AppAccess.decision(200, 100, false, false));
        assertEquals(0L, AppAccess.decision(200, -100, false, false));
    }

    @Test public void decisionsPersistAcrossUpdatesButFinancialExclusionAlwaysWins() {
        assertEquals(100L, AppAccess.decision(100, 100, false, false));
        assertEquals(-100L, AppAccess.decision(100, -100, false, false));
        assertEquals(-100L, AppAccess.decision(100, 100, false, true));
    }
}

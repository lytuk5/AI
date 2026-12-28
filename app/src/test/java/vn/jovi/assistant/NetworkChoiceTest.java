package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class NetworkChoiceTest {
    private static final String GATEWAY = "https://jovi.example/v1/question";
    @Test public void permissionIsBoundToExactProvider() {
        assertTrue(QuestionSettings.matches(true, GATEWAY, GATEWAY, PolicyConsent.VERSION));
        assertFalse(QuestionSettings.matches(true, GATEWAY, "public-search-v1", PolicyConsent.VERSION));
        assertFalse(QuestionSettings.matches(true, GATEWAY, GATEWAY+"/", PolicyConsent.VERSION));
    }

    @Test public void noImplicitPermissionAfterUpdateOrWithdrawal() {
        assertFalse(QuestionSettings.matches(true, GATEWAY, GATEWAY, PolicyConsent.VERSION-1));
        assertFalse(QuestionSettings.matches(false, GATEWAY, GATEWAY, PolicyConsent.VERSION));
        assertFalse(QuestionSettings.matches(true, GATEWAY, "", PolicyConsent.VERSION));
        assertFalse(QuestionSettings.matches(true, "", "", PolicyConsent.VERSION));
    }
}

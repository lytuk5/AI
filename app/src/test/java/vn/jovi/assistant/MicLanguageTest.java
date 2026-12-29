package vn.jovi.assistant;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static vn.jovi.assistant.VoicePack.*;

public class MicLanguageTest {
    @Test public void vietnameseOnFirstUseAlsoWithEnglishUi() {
        assertEquals(VI, preferred(null, "en-US"));
        assertEquals(VI, preferred(null, "vi"));
    }
    @Test public void preserveManualAndFollowAppChoices() {
        assertEquals(VI, preferred("vi-VN", "en"));
        assertEquals(EN, preferred("en_US", "vi"));
        assertEquals(EN, preferred("", "en-US"));
        assertEquals(VI, preferred("", "vi-VN"));
    }
}

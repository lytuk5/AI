package vn.jovi.assistant;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

/** Every utterance has a distinct name in the XML report so regressions are reproducible. */
@RunWith(Parameterized.class)
public class SpokenRevisionMatrixTest {
    @Parameterized.Parameters(name = "{index} {0} => {1}")
    public static List<Object[]> utterances() {
        var apps = List.of("Facebook", "YouTube", "TikTok", "Zalo", "Messenger", "Telegram",
                "Instagram", "Spotify", "Google Maps", "ChatGPT", "WhatsApp");
        List<Object[]> cases = new ArrayList<>();
        for (String original : apps) for (String replacement : apps) {
            if (original.equals(replacement)) continue;
            for (String connector : List.of(", à không, ", " a khong ", " à hổng ", " nói nhầm ", " noi nham ",
                    ", ấy nhầm, ", " nhầm rồi ", " nham roi ", " i mean ", " no instead ")) {
                String command = "mở " + original + connector + "mo " + replacement;
                cases.add(new Object[]{command, replacement});
            }
        }
        assertEquals(1100, cases.size());
        return cases;
    }

    private final String command;
    private final String replacement;

    public SpokenRevisionMatrixTest(String command, String replacement) {
        this.command = command;
        this.replacement = replacement;
    }

    @Test public void correctionKeepsOnlyTheSecondAppAndRequiresApproval() {
        var plan = SpokenRevision.parse(command);
        assertNotNull(command, plan);
        assertEquals(command, 1, plan.steps().size());
        assertEquals(command, replacement, plan.steps().get(0).app());
        assertTrue(command, plan.steps().get(0).needsConfirmation());
        assertFalse(command, CommandSession.simpleLaunch(command));
    }
}

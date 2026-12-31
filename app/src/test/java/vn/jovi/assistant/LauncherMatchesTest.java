package vn.jovi.assistant;

import java.util.Map;
import org.junit.Test;
import static org.junit.Assert.*;

public class LauncherMatchesTest {
    private static String label(String phrase) {
        String request = NaturalPhrases.rewrite(CommandSession.request(phrase));
        assertTrue(phrase + " → " + request, CommandSession.simpleLaunch(request));
        return AppCommands.label(request);
    }

    @Test public void courtesyPhrasesAndStoreOrMusicNames() {
        assertEquals("zalo", label("Mở giúp mình app Zalo ạ"));
        assertEquals("camera a", label("Mở Camera A"));
        assertEquals("ch play", label("Mở ứng dụng CH Play giúp mình nhé"));
        assertEquals("youtube music", label("Mở app YouTube Music giúp mình"));
        assertEquals("google chrome", label("Bạn mở Google Chrome giúp tôi ạ"));
        assertEquals("chrome", label("Bật Chrome giúp tôi"));
        assertFalse(CommandSession.simpleLaunch(AppNames.polite("Mộ Zalo")));
        assertFalse(CommandSession.simpleLaunch(AppNames.polite("Bắt Chrome")));
        assertFalse(CommandSession.simpleLaunch(AppNames.polite("Đừng mở Chrome")));
        assertEquals("", AppNames.sequenceName("Chrome"));
        assertNull(WakeLaunch.target("mở Google Chrome"));
    }

    @Test public void resolvesLocalizedOfficialLauncherAndAsksForAliases() {
        for (String[] test : new String[][] {
                {"ch play","com.android.vending","Play Store"},
                {"google chrome","com.android.chrome","Chrome"},
                {"Maps","com.google.android.apps.maps","Bản đồ"},
                {"Gờ mai lạ","unknown","Gờ mai lạ"},
                {"Bản đồ Google","com.google.android.apps.maps","Maps"},
                {"Drive","com.google.android.apps.docs","Google Drive"},
                {"Gmail","com.google.android.gm","Thư điện tử"},
                {"TikTok","com.ss.android.ugc.trill","Tik Tok"},
                {"zoom","us.zoom.videomeetings","Zoom Workplace"}}) {
            var list = new LauncherMatches<String>(test[0]);
            list.add(test[1], test[2], test[2], false, false, "launcher");
            var result = list.resolve(pkg -> 0);
            assertEquals(test[0], Map.of(test[1], "launcher"), result.matches());
            assertEquals(test[0], 0, result.problem());
            String canonical = AppNames.launcherAlias(test[0]);
            assertEquals(test[0], !canonical.isEmpty() && !canonical.equalsIgnoreCase(test[0]), result.review());
        }
    }

    @Test public void punctuationAndSubtitlesRequireReview() {
        for (String[] test : new String[][] {
                {"vneid demo", "VNeID-Demo"}, {"Nova Pad", "Nova Pad – Notes"},
                {"desk 2026", "Desk-2026"}, {"Lịch Việt", "Lịch Việt: Ngày lễ"}}) {
            var list = new LauncherMatches<String>(test[0]);
            list.add("vn.demo", test[1], "unrelated", false, false, "icon");
            var result = list.resolve(pkg -> 0);
            assertTrue(test[0], result.review());
            assertEquals(test[0], Map.of("vn.demo", "icon"), result.matches());
        }
        var unrelated = new LauncherMatches<String>("Desk 2026");
        unrelated.add("vn.demo", "Desk 2027", "Desk 2026 Pro", false, false, "icon");
        assertTrue(unrelated.resolve(pkg -> 0).matches().isEmpty());
    }

    @Test public void distinguishesMissingPermissionFromMissingAndBlocked() {
        var list = new LauncherMatches<String>("Zalo");
        var missing = list.resolve(pkg -> { throw new AssertionError(); });
        assertTrue(missing.matches().isEmpty());
        assertEquals(0, missing.problem());
        list.add("com.zing.zalo", "Zalo", "Zalo", false, false, "real");
        list.add("vn.demo", "Zalo", "Zalo", false, false, "lookalike");
        var denied = list.resolve(pkg -> pkg.equals("com.zing.zalo") ? R.string.app_launch_permission : 0);
        assertTrue(denied.matches().isEmpty());
        assertEquals(R.string.app_launch_permission, denied.problem());
        assertEquals(R.string.app_policy_blocked, list.resolve(pkg -> R.string.app_policy_blocked).problem());
        for (String restricted : new String[]{"Zalo Pay", "MoMo", "Ngân hàng", "Smart OTP"}) {
            var financial = new LauncherMatches<String>(restricted);
            financial.add("vn.demo", restricted, restricted, false, true, "icon");
            var result = financial.resolve(pkg -> { throw new AssertionError(); });
            assertEquals(restricted, R.string.app_policy_blocked, result.problem());
            assertTrue(result.matches().isEmpty());
        }
    }

    @Test public void localizedSystemAppsAndOverlappingLabels() {
        var list = new LauncherMatches<String>("Bộ sưu tập");
        list.add("vn.demo", "Bộ sưu tập", "Thư viện", false, false, "third party");
        list.add("com.sec.android.gallery3d", "Gallery", "Gallery", true, false, "gallery");
        assertEquals(Map.of("com.sec.android.gallery3d", "gallery"), list.resolve(pkg -> 0).matches());
        var duplicate = new LauncherMatches<String>("Ghi chú");
        duplicate.add("vn.demo", "Ghi chú", "Ghi chú", false, false, "first");
        duplicate.add("vn.demo", "Ghi chú", "Ghi chú", false, false, "second");
        duplicate.add("vn.other", "Notes", "Ghi chú", false, false, "other");
        var result = duplicate.resolve(pkg -> pkg.equals("vn.other") ? R.string.app_launch_permission : 0);
        assertEquals(Map.of("vn.demo", "first"), result.matches());
        assertTrue(result.review());
    }

    @Test public void nicknamesAreAlwaysReviewedAndNeverOverrideRestrictions() {
        var list = new LauncherMatches<String>("viết bài");
        list.add("vn.demo", "Notes", "Notes", false, true, "notes");
        var result = list.resolve(pkg -> 0);
        assertEquals(Map.of("vn.demo", "notes"), result.matches());
        assertTrue(result.review());
        assertEquals(R.string.app_launch_permission, list.resolve(pkg -> R.string.app_launch_permission).problem());
    }
}

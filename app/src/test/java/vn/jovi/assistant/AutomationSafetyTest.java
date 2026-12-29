package vn.jovi.assistant;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;
import static vn.jovi.assistant.DeviceInput.Kind.*;

public class AutomationSafetyTest {
    @Test public void checkEverythingBeforeTheFirstEffect() {
        var actions = List.of("volume", "brightness", "music", "directions");
        for (String problem : actions) {
            var checked = new ArrayList<String>();
            var result = AutomationRun.apply(actions, action -> {
                checked.add(action);
                return action.equals(problem) ? "denied" : null;
            }, action -> {
                fail("unexpected action " + action);
                return null;
            });
            assertTrue(result.preflight());
            assertEquals(actions.indexOf(problem), result.failure());
            assertEquals(actions.subList(0, result.failure() + 1), checked);
            assertEquals(List.of("denied"), result.messages());
        }
    }

    @Test public void stopAfterFirstFailureAndKeepPreviousResponses() {
        var actions = List.of("battery", "volume", "brightness", "music", "directions");
        for (int i = 0; i <= actions.size(); i++) {
            var performed = new ArrayList<String>();
            var failure = i == actions.size() ? "" : actions.get(i);
            var result = AutomationRun.apply(actions, action -> null, action -> {
                performed.add(action);
                return new DeviceCommands.Result(!action.equals(failure), action);
            });
            assertFalse(result.preflight());
            assertEquals(actions.indexOf(failure), result.failure());
            assertEquals(actions.subList(0, Math.min(actions.size(), i + 1)), performed);
            assertEquals(performed, result.messages());
        }
    }

    @Test public void editorUsesTypedStepsAndDoesNotPersistDestination() {
        var plan = new AutomationPlan(true, 0, 5, 3, true);
        String place = "Bến xe Miền Đông";
        assertEquals(List.of(new DeviceInput(BATTERY, -1), new DeviceInput(VOLUME_SET, 0),
                new DeviceInput(BRIGHTNESS_SET, 5), new DeviceInput(NEXT, -1),
                new DeviceInput(DIRECTIONS, -1, place)), plan.steps(place));
        assertFalse(plan.encode().contains(place));
        assertEquals(List.of(), AutomationPlan.defaults(AutomationPlan.CUSTOM).steps(place));
        int option = 0;
        for (var kind : List.of(PLAY, PAUSE, NEXT, PREVIOUS)) {
            var media = new AutomationPlan(false, -1, -1, ++option, false).steps(place);
            assertEquals(List.of(new DeviceInput(kind, -1)), media);
        }
    }

    @Test public void rechecksDestinationInstallationAndActionBeforeDispatch() {
        var input = new DeviceInput(DIRECTIONS, -1, "Bến Thành");
        var target = new AutomationActions.Prepared(input, null, null, 55, 0);
        assertEquals(0, target.changed(target));
        assertEquals(900, new AutomationActions.Prepared(input, 900).changed(target));
        assertEquals(R.string.sequence_target_changed,
                new AutomationActions.Prepared(input, null, null, 56, 0).changed(target));
        assertEquals(R.string.sequence_target_changed,
                new AutomationActions.Prepared(new DeviceInput(DIRECTIONS, -1, "Thủ Đức"),
                        null, null, 55, 0).changed(target));
    }

    @Test public void acceptOnlyAnExplicitWifiSettingsRequestAtTheEnd() {
        for (String text : List.of("Xem pin rồi mở cài đặt Wi-Fi", "Tăng âm lượng xong rồi vào cài đặt wifi",
                "Check battery after that open wi fi settings")) {
            var steps = CommandSequence.parse(text).steps();
            assertEquals(text, 2, steps.size());
            var end = steps.get(1);
            assertTrue(end.opensSettings());
            assertTrue(end.needsConfirmation());
            assertEquals(WIFI_SETTINGS, end.change().kind());
        }
        for (String text : List.of("xem pin rồi tắt wifi", "xem pin rồi bật wifi", "xem pin rồi wifi",
                "xem pin rồi mở cài đặt wifi rồi gọi An", "mở cài đặt wifi rồi xem giờ",
                "check battery and turn on wifi settings"))
            assertTrue(text, CommandSequence.parse(text).steps().isEmpty());
    }

    @Test public void separatedNamesRequireTheSameOfficialLauncherAndApproval() {
        String[][] pairs = {{"Za lô", "Zalo"}, {"Tik Tok", "TikTok"}, {"You Tube", "YouTube"},
                {"Mes sen ger", "Messenger"}};
        for (String[] pair : pairs) {
            var steps = CommandSequence.parse("xem pin rồi mở " + pair[0]).steps();
            assertEquals(pair[0], 2, steps.size());
            assertEquals(pair[1], steps.get(1).app());
            assertTrue(steps.get(1).needsConfirmation());
        }
        for (String name : List.of("Za lô pay", "zlo", "mes sen gơ", "Tít tóc", "Tik Tok Lite", "You Tube gọi An"))
            assertTrue(name, CommandSequence.parse("xem pin rồi mở " + name).steps().isEmpty());
    }

    @Test public void regionalTiktokCannotOverrideDenialOrAmbiguity() {
        var first = new DeviceTarget("main", "com.zhiliaoapp.musically", "Launch", 1L, 0);
        var second = new DeviceTarget("main", "com.ss.android.ugc.trill", "Launch", 2L, 0);
        var missing = new DeviceTarget("", "", "", 0L, R.string.app_missing);
        var blocked = new DeviceTarget("", "", "", 0L, R.string.app_policy_blocked);
        assertEquals(first, AppNames.regional(first, missing));
        assertEquals(second, AppNames.regional(missing, second));
        assertEquals(blocked, AppNames.regional(blocked, second));
        assertEquals(blocked, AppNames.regional(first, blocked));
        assertEquals(R.string.sequence_ambiguous_app, AppNames.regional(first, second).problem());
        assertEquals(second.packageName(), AppNames.official("TikTok VN"));
    }

    @Test public void bufferedSpeechProposesOneKnownAppButNeverACompoundAction() {
        assertEquals("com.zing.zalo", WakeLaunch.target("mo ho minh ung dung za lo voi nhe"));
        assertEquals("com.facebook.orca", WakeLaunch.target("Bạn mở Mê sen giơ giúp mình nhé"));
        assertEquals("com.zhiliaoapp.musically", WakeLaunch.target("vao tic tok"));
        assertEquals("com.google.android.youtube", WakeLaunch.target("mở giu túp"));
        for (String phrase : List.of("mo za lo roi goi me", "mo za lo pay", "mo ung dung messenger gui tin",
                "mộ zalo", "mo youtube tim video", "mo tiktok va xac nhan", "dung mo zalo", "vao messenger hoac zalo"))
            assertNull(phrase, WakeLaunch.target(phrase));
    }

    @Test public void explicitYouTubeSearchWorksWithSiteFirstAndKeepsAccents() {
        for (String text : List.of("Tìm trên YouTube Nhạc thư giãn rồi phát bài thứ hai",
                "Tìm kiếm trên You Tube Nhạc thư giãn, sau đó chọn kết quả thứ 2",
                "Mở YouTube sau đó tìm Nhạc thư giãn rồi sau đó mở bài số 2",
                "Search YouTube for Nhạc thư giãn and then play the second song")) {
            var search = YouTubeSearch.searchAndPlay(text);
            assertNotNull(text, search);
            assertEquals(text, "Nhạc thư giãn", search.query());
            assertEquals(2, search.result());
            assertFalse(YouTubeSearch.malformedSequence(text));
        }
        assertTrue(YouTubeSearch.needsQuery("Tìm trên YouTube"));
        assertTrue(YouTubeSearch.needsQuery("Search YouTube for"));
        assertFalse(YouTubeSearch.needsQuery("Tìm trên YouTube Nhạc"));
        assertFalse(YouTubeSearch.malformedSequence("Tìm trên YouTube Đất phương Nam"));
        assertFalse(YouTubeSearch.malformedSequence("Tìm trên YouTube Rồi tới luôn"));
    }

    @Test public void unrelatedActionsCannotBeSentAsPartOfTheSearch() {
        for (String text : List.of("Tìm trên YouTube nhạc rồi nhắn An", "Tìm trên YouTube mèo và gọi mẹ",
                "Tìm trên YouTube phim rồi gửi cho An rồi mở bài thứ hai", "Search YouTube for cats and send it",
                "Open YouTube then search for jazz then cancel", "Tìm trên YouTube nhạc rồi xác nhận")) {
            assertTrue(text, YouTubeSearch.malformedSequence(text));
            assertNull(text, YouTubeSearch.searchAndPlay(text));
        }
        assertNull(YouTubeSearch.completeQuery("Jazz và gọi Nam"));
        assertTrue(YouTubeSearch.unsafe("Tìm trên YouTube OTP 123456"));
        assertNull(YouTubeSearch.searchAndPlay("Tìm trên YouTube mật khẩu rồi mở bài số 2"));
    }

    @Test public void doNotSendAnotherAppsSearchToYouTube() {
        for (String text : List.of("Tìm trên Tik Tok Đà Lạt rồi mở video thứ hai",
                "Tìm An trên Zalo rồi mở kết quả thứ nhất", "Search for Lana in Messenger and play the second video",
                "Tìm trên YouTube mèo và nhắ\u200bn An")) {
            assertTrue(text, YouTubeSearch.malformedSequence(text));
            assertNull(text, YouTubeSearch.searchAndPlay(text));
        }
        assertNull(YouTubeSearch.completeQuery("An trên Zalo"));
        assertNotNull(YouTubeSearch.searchAndPlay("Tìm video cách sử dụng Zalo trên YouTube rồi mở bài số 2"));
    }

    @Test public void excludePromotedOrMisleadingVideoLabels() {
        for (String label : List.of("[Ad] example - Play video", "Sponsored: example - Play video",
                "Quảng cáo: ví dụ – Phát video", "Python\u202e - Play video", "Python\n - Play video",
                "name".repeat(130) + " - Play video")) assertNull(label, YouTubeControls.videoTitle(label));
        assertEquals("learn android", YouTubeControls.videoTitle("Learn Android - Play video"));
    }
}

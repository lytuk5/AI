package vn.jovi.assistant;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class SpokenRepairsTest {
    private static CommandSequence.Step only(String speech) {
        var plan = SpokenRevision.parse(CommandSession.request(speech));
        assertNotNull(speech, plan);
        assertFalse(speech, plan.cancelled());
        assertEquals(speech, 1, plan.steps().size());
        return plan.steps().get(0);
    }

    private static void noAction(String speech) {
        var plan = SpokenRevision.parse(CommandSession.request(speech));
        assertTrue(speech, plan == null || plan.cancelled() && plan.steps().isEmpty());
    }

    @Test public void pausesAndStuttersResolveOnlyListedAppNames() {
        for (String speech : List.of("Jovi ơi, ừm, mở mở YouTube giúp mình với nha",
                "Bạn ơi, ờ… mở giùm tui YouTube đi", "um mo mo youtube dum toi voi",
                "Mở… ờ, mở ứng dụng YouTube nhé", "Mở YouTube YouTube giùm mình")) {
            var step = only(speech);
            assertEquals(speech, "YouTube", step.app());
            assertTrue(speech, step.needsConfirmation());
        }
    }

    @Test public void completeCorrectionWithCourtesyKeepsOnlyReplacement() {
        for (String speech : List.of("Mở giùm mình YouTube, à mình nói nhầm, mở Zalo nha",
                "um mo youtube y minh la mo zalo giup minh", "Mở mở YouTube, à không, vào Zalo đi",
                "Mở Facebook… ý tui là mở Zalo giùm tui", "Mở YouTube… à không, ý mình là mở Zalo nhé")) {
            var step = only(speech);
            assertEquals(speech, "Zalo", step.app());
            assertTrue(speech, step.needsConfirmation());
            assertFalse(speech, CommandSession.simpleLaunch(speech));
        }
    }

    @Test public void localEditsRequireTheSameSubjectAndTwoCompleteRequests() {
        assertEquals(DeviceInput.Kind.TORCH_OFF, only("Bật đèn pin, à không, tắt đèn pin đi").change().kind());
        assertEquals(DeviceInput.Kind.VOLUME_DOWN, only("tang am luong a nham giam am luong").change().kind());
        assertEquals(new DeviceInput(DeviceInput.Kind.VOLUME_SET, 30),
                only("Chỉnh âm lượng 60%, ý mình là chỉnh âm lượng 30%").change());
        assertEquals(DeviceInput.Kind.BRIGHTNESS_UP,
                only("Giảm độ sáng, nhầm rồi, tăng độ sáng giúp mình").change().kind());
        for (String speech : List.of("Bật đèn pin à không tắt", "Giảm âm lượng à không 20%",
                "Tăng độ sáng à không mở YouTube", "Bật đèn pin, à không, tăng âm lượng",
                "Tắt đèn pin à không bật Bluetooth", "Mở YouTube à không bật đèn pin",
                "Mở YouTube à không Zalo", "Giảm âm lượng à không mở cài đặt wifi")) noAction(speech);
    }

    @Test public void deviceAndReadOnlyPausesKeepMeaning() {
        assertEquals(DeviceInput.Kind.TORCH_ON, only("Ờ… bật bật đèn pin giùm tui với nha").change().kind());
        assertEquals(DeviceInput.Kind.VOLUME_DOWN, only("Giam um giam am luong mot chut nhe").change().kind());
        assertEquals(new DeviceInput(DeviceInput.Kind.BRIGHTNESS_SET, 45),
                only("Ừm, chỉnh độ sáng màn hình 45% giúp mình").change());
        assertEquals(ShortDialogue.Topic.BATTERY, only("Ờ, pin pin còn bao nhiêu phần trăm vậy?").topic());
        assertEquals(ShortDialogue.Topic.TIME, only("um bay gio may may gio roi?").topic());
        assertFalse(only("ừm, hôm nay, ờ, thứ mấy?").needsConfirmation());
    }

    @Test public void repeatedActionCannotApproveItself() {
        var plan = SpokenRevision.parse("Ừm bật bật đèn pin giúp tôi");
        assertNotNull(plan);
        var gate = new CommandSession.Confirmation();
        var changes = new ArrayList<DeviceInput.Kind>();
        Runnable run = () -> plan.run(gate, () -> 100L, step -> {
            changes.add(step.change().kind());
            return new DeviceCommands.Result(true, "ok");
        }, (index, report) -> {}, report -> {});
        run.run();
        assertFalse(gate.consume("ừm xác nhận", 150L));
        assertTrue(changes.isEmpty());
        run.run();
        assertTrue(gate.consume("xác nhận", 150L));
        assertFalse(gate.consume("xác nhận", 151L));
        assertEquals(List.of(DeviceInput.Kind.TORCH_ON), changes);
    }

    @Test public void neverRewriteUserContentOrSensitiveActions() {
        for (String prefix : List.of("Nhắn An là ", "Ghi chú ", "Tìm trên YouTube ", "Gõ ",
                "Dịch từ ", "Giải thích ", "Đừng ", "dung ", "Không ", "Khoan ", "Chớ ", "Nhớ ")) {
            assertNull(prefix, SpokenRevision.parse(prefix + "ừm mở mở YouTube à không mở Facebook"));
            noAction(prefix + "ừm bật bật đèn pin");
        }
        for (String tail : List.of("xác nhận", "hủy", "gọi mẹ", "gửi tin cho An", "bấm đồng ý",
                "mở mở MoMo", "mở mở Zalo Pay", "mở mở Facebuk", "mở mở ứng dụng tùy ý",
                "bật bật Wi-Fi", "nhắc nhắc tôi mở YouTube", "mở mở YouTube OTP 123456",
                "tăng tăng âm lượng lên 50 50%", "chỉnh chỉnh độ sáng 0%", "mở mở YouTube và Zalo",
                "không mở mở YouTube", "bật bật đèn pin rồi gọi mẹ", "mở mở YouTube à không đừng mở Zalo",
                "mở mở YouTube à không mở Zalo à nhầm mở Facebook", "mở mở YouTube à không mở Zalo hả"))
            noAction("Ừm, " + tail);
    }

    @Test public void questionMarkersNeverAuthorizeAnAction() {
        for (String end : List.of("?", "？", "⁉", " à", " hả", " ko", " không", " được không",
                " phải không", " hay sao", " làm gì", " là gì", " nhỉ", " thật à", " thôi hủy")) {
            noAction("ừm mở mở Zalo" + end);
            noAction("ừm bật bật đèn pin" + end);
            noAction("mở YouTube à không mở Facebook" + end);
        }
    }

    @Test public void exactEchoOfAWholeRequestRunsOnlyOnce() {
        assertEquals("Zalo", only("Mở Zalo, mở Zalo").app());
        assertEquals("YouTube", only("Ờ… ừm, mở YouTube mở YouTube").app());
        assertEquals(DeviceInput.Kind.VOLUME_UP, only("Tăng âm lượng… tăng âm lượng").change().kind());
        assertEquals(DeviceInput.Kind.TORCH_ON, only("bat den pin bat den pin").change().kind());
        noAction("Mở Zalo, mở YouTube");
        noAction("mở Zalo Zalo Pay");
        noAction("tăng âm lượng 30% tăng âm lượng 50%");
        noAction("xác nhận xác nhận");
    }

    @Test public void informalCourtesyAndReadOnlyCorrections() {
        assertEquals("Spotify", only("Phiền bạn mở Spotify giúp mình với ạ").app());
        assertEquals("Spotify", only("nho ban mo spotify dum tui nhe").app());
        assertEquals(DeviceInput.Kind.TORCH_OFF, only("À, nhờ bạn tắt đèn pin ạ").change().kind());
        assertEquals(ShortDialogue.Topic.DATE, only("Mấy giờ rồi, à nhầm, hôm nay thứ mấy?").topic());
        assertFalse(only("Mấy giờ rồi, ý mình là pin còn bao nhiêu?").needsConfirmation());
        noAction("Mấy giờ rồi à nhầm mở Facebook");
        noAction("Mở Facebook, ý mình là pin còn bao nhiêu");
    }

    @Test public void preserveAccentedVerbsAndUnrelatedLabels() {
        for (String request : List.of("mộ YouTube", "mơ YouTube", "bát đèn pin", "tặng âm lượng",
                "tàng độ sáng", "mô Zalo", "hay mở Facebook", "bạn có thể mở Zalo")) {
            noAction("ừm " + request);
            noAction("mở YouTube à không " + request);
        }
        assertNull(SpokenRevision.parse("Mở YouTube rồi tìm bài hát Ý mình là"));
        assertTrue(CommandSession.simpleLaunch("mở Bim Bim"));
        assertTrue(CommandSession.simpleLaunch("mở bệnh viện Nhi Đồng"));
        assertTrue(CommandSession.simpleLaunch("mở Khoi Studio"));
    }

    @Test public void neverExtractAnActionAtEitherEndOfAnUnsafeCorrection() {
        for (String verb : List.of("mở Zalo", "bật đèn pin", "tăng âm lượng", "giảm độ sáng")) {
            for (String prefix : List.of("đừng", "dung", "không", "khong", "khoan", "khỏi", "thôi",
                    "chớ", "hủy", "không được", "đọc", "nhắn Mai là", "nhập", "hãy viết",
                    "vì sao", "nếu", "bạn hay", "bạn có thể", "có nên", "xác nhận")) {
                String denied = prefix + " " + verb;
                noAction("ừm, " + denied);
                noAction(denied + " à nhầm " + verb);
                noAction(verb + " à nhầm " + denied);
            }
            for (String suffix : List.of("được không", "phải không", "hả", "nhỉ", "à", "thôi hủy",
                    "và gửi tin nhắn", "với OTP 123456", "à không " + verb)) {
                noAction(verb + ", ý mình là " + verb + " " + suffix);
            }
        }
    }

    @Test public void ordinaryRequestsStayOnExistingRoutes() {
        for (String speech : List.of("mở YouTube", "bật đèn pin", "mở Google Maps", "kiểm tra pin",
                "đặt báo thức 7 giờ", "mấy giờ rồi", "thời tiết ở TP.HCM", "mở YouTube rồi tìm video nhạc",
                "chỉnh âm lượng xuống 20%", "xác nhận", "Ừm, xác nhận", "đừng mở YouTube",
                "mở YouTube " + "ừm ".repeat(200))) assertNull(speech, SpokenRevision.parse(speech));
    }
}

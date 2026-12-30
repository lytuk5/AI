package vn.jovi.assistant;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class SequenceActionsTest {
    private static CommandSequence valid(String phrase) {
        var plan = CommandSequence.parse(phrase);
        assertNotNull(phrase, plan);
        assertFalse(phrase, plan.cancelled());
        assertEquals(phrase, 0, plan.unsupportedStep());
        assertFalse(phrase, plan.steps().isEmpty());
        return plan;
    }

    @Test public void exactAppNameIsTheLastStepOnly() {
        for (String phrase : List.of("giảm âm lượng xuống 30% rồi mở Zalo",
                "giảm âm lượng còn ba mươi phần trăm, sau đó mở ứng dụng Zalo",
                "set media volume to thirty percent then open Zalo")) {
            var plan = valid(phrase);
            assertEquals(2, plan.steps().size());
            var local = plan.steps().get(0);
            assertEquals(new DeviceInput(DeviceInput.Kind.VOLUME_SET, 30), local.change());
            assertFalse(local.external());
            var launch = plan.steps().get(1);
            assertTrue(launch.external());
            assertTrue(launch.needsConfirmation());
            assertEquals("Zalo", launch.app());
            assertEquals("com.zing.zalo", AppNames.official(launch.app()));
        }
        assertEquals("Zalo", valid("Xem pin rồi mở Zalo").steps().get(1).app());
        assertEquals("YouTube", valid("Xem giờ và giảm âm lượng rồi mở YouTube").steps().get(2).app());
    }

    @Test public void bluetoothOnlyOpensSettingsAndMayAlsoStartAReviewedPlan() {
        for (String phrase : List.of("xem pin rồi bật Bluetooth",
                "giảm độ sáng rồi mở cài đặt Bluetooth", "volume down and turn off Bluetooth")) {
            var step = valid(phrase).steps().get(1);
            assertTrue(step.opensSettings());
            assertTrue(step.needsConfirmation());
            assertFalse(DeviceCommands.localOnly(step.change()));
            assertNull(step.app());
        }
        assertTrue(valid("Bật Bluetooth rồi xem pin").startsInSettings());
        assertNull(CommandSequence.parse("Bật Bluetooth"));
        assertNull(CommandSequence.parse("Mở Zalo"));
        assertNull(CommandSequence.parse("Mở YouTube rồi tìm nhạc và phát video thứ hai"));
    }

    @Test public void unsupportedOrPrivateSuffixNeverRunsEarlierSteps() {
        for (String tail : List.of("mở Zalo Pay", "mở Zalo rồi nhắn An", "mở zlo",
                "mở Zalo Lite", "mở Zalo hay Messenger", "mở Zalo hoặc Telegram",
                "mở ngân hàng", "mở tin nhắn", "mở ví điện tử", "mở MoMo", "mở nó",
                "mở Zalo và mở YouTube", "mở Zalo rồi gọi mẹ", "mở Zalo và bấm gửi",
                "mở Zalo OTP 123456", "mở Zalo, đọc màn hình", "mở Zalo để gửi tiền",
                "mở Zalo nếu có thể", "mở Zalo rồi xem pin", "mở Bluetooth rồi tăng độ sáng",
                "mở YouTube rồi tìm nhạc", "nhắn cho An là mở Zalo", "xác nhận")) {
            var plan = CommandSequence.parse("Giảm âm lượng xuống 30% rồi " + tail);
            assertNotNull(tail, plan);
            assertTrue(tail, plan.steps().isEmpty());
            assertEquals(tail, 2, plan.unsupportedStep());
        }
        assertEquals(3, CommandSequence.parse("Xem giờ rồi xem pin rồi gọi mẹ").unsupportedStep());
        assertEquals(4, CommandSequence.parse("Xem giờ rồi xem pin rồi tăng âm lượng rồi mở Zalo").unsupportedStep());
        assertTrue(CommandSequence.parse("Tăng âm lượng rồi đừng mở Zalo").cancelled());
        assertNull(CommandSequence.parse("Nhắn An là giảm âm lượng xuống 30% rồi mở Zalo"));
    }

    @Test public void actionsNeedIndividualExplicitApproval() {
        var plan = valid("Giảm âm lượng xuống 30% rồi mở Zalo");
        var reviews = new ArrayList<Integer>();
        var actions = new ArrayList<String>();
        var results = new ArrayList<String>();
        var gate = new CommandSession.Confirmation();
        plan.run(gate, () -> 0L, step -> {
            String name = step.external() ? step.app() : step.change().kind().name();
            actions.add(name);
            return new DeviceCommands.Result(true, name);
        }, (index, report) -> reviews.add(index), results::add);
        assertTrue(actions.isEmpty());
        assertEquals(List.of(0), reviews);
        assertTrue(gate.consume("Xác nhận", 1));
        assertEquals(List.of("VOLUME_SET"), actions);
        assertEquals(List.of(0,1), reviews);
        assertTrue(results.isEmpty());
        assertTrue(gate.consume("Xác nhận", 2));
        assertEquals(List.of("VOLUME_SET", "Zalo"), actions);
        assertEquals(List.of("VOLUME_SET\nZalo"), results);
        assertFalse(gate.consume("Xác nhận", 3));
    }

    @Test public void stoppingOrTimingOutNeverOpensAnApp() {
        for (String response : List.of("không", "hủy", "xác nhận rồi gửi", "đồng ý và mở", "expired", "locked")) {
            var plan = valid("Giảm âm lượng xuống 30% rồi mở Zalo");
            var gate = new CommandSession.Confirmation();
            plan.run(gate, () -> 0L, step -> {
                assertFalse(step.external());
                return new DeviceCommands.Result(true, "ok");
            }, (index, report) -> {}, result -> fail(response));
            assertTrue(gate.consume("Xác nhận", 1));
            if (response.equals("locked")) gate.clear();
            if (response.equals("expired")) assertFalse(gate.consume("Xác nhận", 45_000));
            else assertFalse(gate.consume(response, 2));
            assertFalse(gate.consume("Xác nhận", 3));
        }
    }

    @Test public void failedLocalStepSkipsDestination() {
        var plan = valid("Giảm âm lượng xuống 30% rồi mở Zalo");
        var gate = new CommandSession.Confirmation();
        var results = new ArrayList<String>();
        plan.run(gate, () -> 0, step -> {
            assertFalse(step.external());
            return new DeviceCommands.Result(false, "permission");
        }, (index, report) -> assertEquals(0, (int) index), results::add);
        assertTrue(gate.consume("confirm", 1));
        assertFalse(gate.pending());
        assertEquals(List.of("permission"), results);
    }

    @Test public void changedDestinationOrInstallationDoesNotMatchApproval() {
        var target = new DeviceTarget("launcher", "com.zing.zalo", "Launcher", 12L, 0);
        assertTrue(target.available());
        assertTrue(new DeviceTarget("launcher", "com.zing.zalo", "Launcher", 12L, 0).checkedAgainst(target).available());
        assertFalse(new DeviceTarget("launcher", "com.zing.zalo", "Launcher", 13L, 0).checkedAgainst(target).available());
        assertFalse(new DeviceTarget("launcher", "com.zing.zalo", "Other", 12L, 0).checkedAgainst(target).available());
        assertFalse(new DeviceTarget("launcher", "other", "Launcher", 12L, 0).checkedAgainst(target).available());
        assertEquals(123, new DeviceTarget("", "", "", 0L, 123).checkedAgainst(target).problem());
    }

    @Test public void requestedVolumeUsesAvailableHardwareSteps() {
        assertEquals(5, DeviceCommands.volumeIndex(30, 0, 15));
        assertEquals(3, DeviceCommands.volumeIndex(30, 0, 10));
        assertEquals(2, DeviceCommands.volumeIndex(0, 2, 22));
        assertEquals(8, DeviceCommands.volumeIndex(30, 2, 22));
        assertEquals(22, DeviceCommands.volumeIndex(100, 2, 22));
    }
}

package vn.jovi.assistant;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

public class ManualSequenceTest {
    private static final String REQUEST = "Bật Bluetooth, giảm âm lượng xuống 30% rồi mở YouTube";

    @Test public void bluetoothThenVolumeThenOfficialLauncherUseSeparateSteps() {
        for (String text : List.of(REQUEST, "Jovi ơi, bật Bluetooth rồi giảm âm lượng còn ba mươi phần trăm và mở You Tube",
                "bat bluetooth, giam am luong xuong 30% roi mo youtube",
                "turn on Bluetooth then set media volume to thirty percent and then open YouTube")) {
            var plan = CommandSequence.parse(text);
            assertNotNull(text, plan);
            assertTrue(text, plan.startsInSettings());
            assertEquals(text, 3, plan.steps().size());
            var open = plan.steps().get(0);
            assertEquals(DeviceInput.Kind.BLUETOOTH_SETTINGS, open.change().kind());
            assertTrue(open.external());
            assertFalse(DeviceCommands.localOnly(open.change()));
            assertEquals(new DeviceInput(DeviceInput.Kind.VOLUME_SET, 30), plan.steps().get(1).change());
            assertEquals("com.google.android.youtube", AppNames.official(plan.steps().get(2).app()));
            assertTrue(plan.steps().stream().allMatch(CommandSequence.Step::needsConfirmation));
        }
    }

    @Test public void noPartialExecutionForPrivateUnsupportedOrCancelledSuffixes() {
        for (String tail : List.of("gọi cho An", "nhắn tin cho mẹ", "đọc màn hình", "gửi OTP 123456",
                "xóa dữ liệu", "mở ngân hàng", "gửi tiền", "mở Zalo rồi nhắn Lan", "mở cài đặt Wi-Fi",
                "tắt Bluetooth", "mở YouTube rồi tìm mèo", "giảm âm lượng xuống 101%", "xác nhận",
                "giảm âm lượng rồi xem giờ rồi mở YouTube", "tăng âm lượng rồi gọi mẹ", "hủy", "đừng mở YouTube")) {
            var plan = CommandSequence.parse("Bật Bluetooth, " + tail);
            assertNotNull(tail, plan);
            assertTrue(tail, plan.steps().isEmpty());
            assertFalse(tail, plan.startsInSettings());
        }
        assertTrue(CommandSequence.parse("Bật Bluetooth rồi thôi").cancelled());
        assertTrue(CommandSequence.parse("Bật Bluetooth rồi giảm âm lượng rồi hủy").cancelled());
        assertNull(CommandSequence.parse("Nhắn cho Mai là " + REQUEST));
        assertNull(CommandSequence.parse("Bật Bluetooth"));
        assertFalse(CommandSequence.parse("Xem pin rồi bật Bluetooth").startsInSettings());
    }

    @Test public void manualStepDoesNotAutoRunEvenAReadWhenSettingsOpens() {
        var plan = CommandSequence.parse("Tắt Bluetooth rồi xem pin");
        var gate = new CommandSession.Confirmation();
        var actions = new ArrayList<String>();
        var approvals = new ArrayList<Integer>();
        plan.run(gate, () -> 0, step -> {
            actions.add(step.text());
            return new DeviceCommands.Result(true, "ok");
        }, (index, prior) -> approvals.add(index), report -> fail(report));
        assertTrue(actions.isEmpty());
        assertTrue(gate.consume("confirm", 1));
        assertEquals(1, actions.size());
        assertEquals(List.of(0, 1), approvals);
        assertFalse(gate.consume("hủy", 2));
        assertFalse(gate.consume("xác nhận", 3));
        assertEquals(1, actions.size());
    }

    @Test public void oneApprovalPerActionAndStopOnFailureOrExpiry() {
        for (int failure : List.of(0, 1, 2, 3, 4)) {
            var plan = CommandSequence.parse(REQUEST);
            var gate = new CommandSession.Confirmation();
            var done = new ArrayList<String>();
            var reviews = new ArrayList<Integer>();
            var outcomes = new ArrayList<String>();
            plan.run(gate, () -> 0, step -> {
                boolean ok = done.size() != failure;
                done.add(step.app() != null ? step.app() : step.change().kind().name());
                return new DeviceCommands.Result(ok, ok ? "ok" : "failed");
            }, (index, prior) -> reviews.add(index), outcomes::add);
            assertTrue(done.isEmpty());
            assertTrue(gate.consume("confirm", 1));
            if (failure == 4) {
                assertFalse(gate.consume("confirm", 45_000));
                assertTrue(outcomes.isEmpty());
                assertEquals(List.of("BLUETOOTH_SETTINGS"), done);
            } else {
                if (failure > 0) assertTrue(gate.consume("confirm", 2));
                if (failure > 1) assertTrue(gate.consume("confirm", 3));
                assertEquals(List.of("BLUETOOTH_SETTINGS", "VOLUME_SET", "YouTube")
                        .subList(0, Math.min(3, failure + 1)), done);
                assertEquals(done.size(), reviews.size());
                assertEquals(1, outcomes.size());
                assertEquals(failure < 3, outcomes.get(0).endsWith("failed"));
            }
            assertFalse(gate.consume("confirm", 4));
        }
    }

    @Test public void requireActualPauseAndReturnAndNeverResumeAStoppedPlan() {
        var flow = new SequenceReview.Handoff();
        assertTrue(flow.canApprove());
        flow.opening();
        flow.resume();
        assertFalse(flow.canApprove());
        flow.pause();
        assertFalse(flow.canApprove());
        flow.resume();
        assertTrue(flow.canApprove());
        flow.pause();
        flow.resume();
        assertTrue(flow.stopped());
        assertFalse(flow.canApprove());
        for (boolean away : List.of(true, false)) {
            var cancelled = new SequenceReview.Handoff();
            if (away) cancelled.opening();
            cancelled.pause();
            cancelled.stop();
            cancelled.resume();
            assertFalse(cancelled.canApprove());
        }
    }

    @Test public void naturalBedtimeOpensReviewOnlyForStandaloneRequests() {
        for (String phrase : List.of("anh đi ngủ đây", "Jovi, anh đi ngủ đây!", "chị đi ngủ nha",
                "tui sắp đi ngủ rồi", "I’m going to bed")) {
            assertNull(phrase, NaturalPhrases.suggestion(phrase));
            assertEquals(phrase, -1, AutomationPlan.select(phrase));
            assertTrue(phrase, RoutineCommands.handles(NaturalPhrases.rewrite(phrase)));
        }
        for (String phrase : List.of("đừng đi ngủ", "anh đi ngủ đây rồi gọi mẹ",
                "nhắn cho An là anh đi ngủ đây", "ghi chú anh đi ngủ đây", "I’m going to bed and send a message"))
            assertFalse(phrase, RoutineCommands.handles(NaturalPhrases.rewrite(phrase)));
    }
}

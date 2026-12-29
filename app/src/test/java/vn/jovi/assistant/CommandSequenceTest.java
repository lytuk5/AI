package vn.jovi.assistant;

import org.junit.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;
import static vn.jovi.assistant.ShortDialogue.Topic.*;

public class CommandSequenceTest {
    private static CommandSequence valid(String phrase) {
        var plan = CommandSequence.parse(phrase);
        assertNotNull(phrase, plan);
        assertFalse(phrase, plan.cancelled());
        assertFalse(phrase, plan.steps().isEmpty());
        return plan;
    }

    @Test public void joinsIndependentQuestionsWithoutLosingFinalRoi() {
        for (String phrase : List.of("Jovi, xem pin và mấy giờ rồi?", "Kiểm tra pin, sau đó xem giờ",
                "Pin còn bao nhiêu? Bây giờ là mấy giờ rồi?", "Xem pin rồi cho mình biết giờ",
                "Check battery and then what time is it?", "kiem tra pin va xem gio")) {
            var plan = valid(phrase);
            assertEquals(phrase, 2, plan.steps().size());
            assertEquals(phrase, BATTERY, plan.steps().get(0).topic());
            assertEquals(phrase, TIME, plan.steps().get(1).topic());
        }
        var plan = valid("Mấy giờ rồi, hôm nay là thứ mấy và âm lượng bao nhiêu?");
        assertEquals(3, plan.steps().size());
        assertEquals(TIME, plan.steps().get(0).topic());
        assertEquals(DATE, plan.steps().get(1).topic());
        assertEquals(VOLUME, plan.steps().get(2).topic());
    }

    @Test public void freeTextAndOtherHandlersKeepTheirEntireOriginalInput() {
        for (String phrase : List.of("Hôm nay là thứ mấy, ngày bao nhiêu?", "mấy giờ rồi nhỉ?",
                "Nhắn An là kiểm tra pin rồi bật đèn pin", "Trả lời là xem giờ và gọi An",
                "Ghi chú mua sữa, xem pin và tăng âm lượng", "Chỉ đường đến Hòa Bình, Quận 1",
                "Mở YouTube rồi tìm nhạc và phát video thứ hai", "Tìm video pin và âm lượng",
                "Hẹn giờ một phút rồi gọi mẹ", "Thời tiết ở Hà Nội và Đà Nẵng?",
                "Đặt báo thức lúc 7 giờ rồi hủy", "why do cats and dogs fight?")) {
            assertNull(phrase, CommandSequence.parse(phrase));
        }
    }

    @Test public void unapprovedTailSuppressesTheEntireSequence() {
        for (String phrase : List.of("Mấy giờ rồi và gọi An", "Xem pin rồi nhắn Nam",
                "Xem pin rồi đọc màn hình", "Xem pin rồi mở Zalo Pay", "Kiểm tra pin rồi đọc OTP 123456",
                "Bật đèn pin rồi xác nhận", "Xem giờ rồi nhập mã PIN", "Kiểm tra pin và bấm gửi",
                "Xem pin và tắt wifi", "Kiểm tra pin rồi độ sáng 4%", "Bật đèn pin rồi chỉnh âm lượng 110%",
                "Bật đèn pin rồi làm lại", "Pin và âm lượng và ngày mấy và mấy giờ",
                "Tăng âm lượng và", "bật đèn pin rồi mở ngân hàng", "battery and unlock phone")) {
            var plan = CommandSequence.parse(phrase);
            assertNotNull(phrase, plan);
            assertTrue(phrase, plan.steps().isEmpty());
        }
    }

    @Test public void explicitStopAndNegationsPreemptExecution() {
        for (String phrase : List.of("Bật đèn pin rồi thôi", "Xem giờ, hủy đi",
                "Xem pin rồi đừng tăng âm lượng", "Xem pin rồi dừng lại", "turn on flashlight then cancel all")) {
            var plan = CommandSequence.parse(phrase);
            assertNotNull(phrase, plan);
            assertTrue(phrase, plan.cancelled());
            assertTrue(phrase, plan.steps().isEmpty());
        }
        for (String phrase : List.of("Thôi, hủy đi!", "Hủy tất cả", "dừng lại", "ngừng ngay",
                "dừng các lệnh còn lại", "thôi không cần nữa", "đừng làm nữa", "Hủy lệnh này",
                "stop now", "cancel everything", "never mind"))
            assertTrue(phrase, CommandParser.isCancel(CommandParser.command(phrase)));
        for (String phrase : List.of("Bấm Hủy", "dừng video", "dừng đọc", "đúng", "dùng", "đúng rồi",
                "Nhắn Nam là thôi", "Trả lời là dừng lại", "Stop reading", "cancel my alarm"))
            assertFalse(phrase, CommandParser.isCancel(CommandParser.command(phrase)));
    }

    @Test public void readOnlyQuestionsReturnOneCombinedAnswerInOrder() {
        var plan = valid("Pin còn bao nhiêu rồi mấy giờ rồi và hôm nay thứ mấy?");
        var gate = new CommandSession.Confirmation();
        var answers = new ArrayList<String>();
        plan.run(gate, () -> 0L, step -> new DeviceCommands.Result(true, step.topic().name()),
                (i, report) -> fail(report), answers::add);
        assertFalse(gate.pending());
        assertEquals(List.of("BATTERY\nTIME\nDATE"), answers);
    }

    @Test public void eachChangeNeedsItsOwnReviewBeforeItRuns() {
        var plan = valid("Xem pin rồi chỉnh âm lượng ba mươi phần trăm và bật đèn pin");
        assertEquals(new DeviceInput(DeviceInput.Kind.VOLUME_SET, 30), plan.steps().get(1).change());
        var gate = new CommandSession.Confirmation();
        var steps = new ArrayList<String>();
        var reviews = new ArrayList<Integer>();
        var answers = new ArrayList<String>();
        plan.run(gate, () -> 100L, step -> {
            String label = step.needsConfirmation() ? step.change().kind().name() : step.topic().name();
            steps.add(label);
            return new DeviceCommands.Result(true, label);
        }, (index, report) -> reviews.add(index), answers::add);
        assertEquals(List.of("BATTERY"), steps);
        assertEquals(List.of(1), reviews);
        assertTrue(gate.consume("Xác nhận", 150));
        assertEquals(List.of("BATTERY", "VOLUME_SET"), steps);
        assertEquals(List.of(1, 2), reviews);
        assertTrue(answers.isEmpty());
        assertTrue(gate.consume("Xác nhận", 151));
        assertFalse(gate.pending());
        assertEquals(List.of("BATTERY\nVOLUME_SET\nTORCH_ON"), answers);
        assertFalse(gate.consume("Xác nhận", 152));
    }

    @Test public void cancellationInvalidResponseExpiryAndLockDropTheContinuation() {
        for (String reply : List.of("Hủy", "dừng lại", "đừng làm", "confirm and send", "lock", "expired")) {
            var plan = valid("Bật đèn pin rồi tăng âm lượng và xem pin");
            var gate = new CommandSession.Confirmation();
            var steps = new ArrayList<String>();
            plan.run(gate, () -> 100L, step -> {
                steps.add(step.text());
                return new DeviceCommands.Result(true, step.text());
            }, (index, report) -> {}, result -> fail(reply));
            assertTrue(gate.consume("confirm", 101));
            if (reply.equals("lock")) gate.clear();
            if (reply.equals("expired")) assertFalse(gate.consume("confirm", 45100));
            else assertFalse(gate.consume(reply, 102));
            assertFalse(gate.consume("confirm", 103));
            assertEquals(reply, List.of("bật đèn pin"), steps);
        }
    }

    @Test public void failureEndsPlanAndReportsPriorSuccess() {
        var plan = valid("Xem pin rồi tăng độ sáng và bật đèn pin");
        var gate = new CommandSession.Confirmation();
        var results = new ArrayList<String>();
        plan.run(gate, () -> 0, step -> step.needsConfirmation()
                        ? new DeviceCommands.Result(false, "no permission") : new DeviceCommands.Result(true, "battery"),
                (index, report) -> assertEquals(1, (int)index), results::add);
        assertTrue(gate.consume("confirm", 1));
        assertFalse(gate.pending());
        assertEquals(List.of("battery\nno permission"), results);
    }
}

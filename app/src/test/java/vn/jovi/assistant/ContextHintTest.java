package vn.jovi.assistant;

import android.os.PowerManager;

import org.junit.Test;

import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;

import static org.junit.Assert.*;
import static vn.jovi.assistant.ContextHint.Kind.*;

public class ContextHintTest {
    private static ContextHint suggest(String phrase) {
        return NaturalPhrases.suggestion(CommandSession.request(phrase));
    }

    private static void examples(ContextHint.Kind kind, String... phrases) {
        for (String phrase : phrases) {
            var hint = suggest(phrase);
            assertNotNull(phrase, hint);
            assertEquals(phrase, kind, hint.kind());
            assertEquals(phrase, hint, suggest(Normalizer.normalize(phrase, Normalizer.Form.NFD)));
            assertEquals(phrase, hint, suggest(phrase.toUpperCase(Locale.ROOT)));
        }
    }

    @Test public void sleepIntentSuggestsAnEditorAndPreservesDirectCommands() {
        examples(BEDTIME, "Jovi ơi, mình muốn đi ngủ rồi", "Tôi buồn ngủ quá", "Tui định đi ngủ sớm",
                "Đến giờ đi ngủ rồi!", "Mình đang buồn ngủ", "Mình sắp ngủ", "toi muon ngu", "I want to go to bed", "I’m sleepy");
        for (String phrase : new String[]{"Chuẩn bị đi ngủ", "Tôi sắp đi ngủ", "Mở chế độ ngủ",
                "Tao chuẩn bị đi ngủ", "Open bedtime routine", "Good night"}) {
            assertNull(phrase, suggest(phrase));
            assertTrue(phrase, RoutineCommands.handles(NaturalPhrases.rewrite(phrase)));
        }
    }

    @Test public void studyHintOffersARealTimerOrTheExistingTemplate() {
        examples(STUDY, "Jovi, mình muốn học bài", "Tui cần tập trung để học", "Đến giờ học rồi",
                "Em sắp ôn thi", "Tôi muốn bắt đầu học", "Hoc bai thoi", "I need to study");
        assertEquals(25, suggest("Tôi cần học bài").minutes());
        assertEquals(35, suggest("Jovi ơi, mình muốn học bài trong ba mươi lăm phút nhé").minutes());
        assertEquals(1, suggest("Mình muốn học 1 phút").minutes());
        assertEquals(60, suggest("Mình muốn học một giờ").minutes());
        assertEquals(30, suggest("Mình muốn học trong nửa tiếng").minutes());
        assertEquals(120, suggest("Mình muốn ôn bài trong hai tiếng").minutes());
        assertEquals(120, suggest("I need to study for 120 minutes").minutes());
        assertEquals(90, suggest("Mình muốn học một giờ rưỡi").minutes());
        assertEquals(90, suggest("Mình muốn học một tiếng ba mươi phút").minutes());
        assertEquals(90, suggest("I need to study for 1 hour and 30 minutes").minutes());
        assertEquals(30, suggest("Tôi muốn ôn thi nửa giờ").minutes());
        assertEquals(25, suggest("Tôi muốn học bây giờ").minutes());
        assertEquals(420, suggest("Bây giờ tôi muốn học bảy giờ nhé").minutes());
        assertEquals(450, suggest("Tôi muốn học bảy giờ ba mươi phút").minutes());
        for (String prompt : new String[]{"Bắt đầu học", "Mở chế độ học tập", "Open study mode"}) {
            assertNull(prompt, suggest(prompt));
            assertEquals(0, AutomationPlan.select(prompt));
        }
        for (String prompt : new String[]{"Hẹn giờ 25 phút", "Set a timer for 25 minutes"}) {
            assertNull(prompt, suggest(prompt));
            assertEquals(1500, ClockInput.timerSeconds(NaturalPhrases.rewrite(prompt)));
        }
    }

    @Test public void beginsOnlyFromAPhoneHeatReport() {
        examples(HEAT, "Jovi ơi, máy nóng quá!", "Điện thoại của mình đang nóng lên",
                "Máy tui nóng quá, phải làm sao?", "Điện thoại có bị nóng không?",
                "Cách hạ nhiệt máy", "Sao máy của tôi đang bị nóng dữ vậy?", "may nong qua", "My phone is overheating");
        assertEquals(R.string.hint_heat_none, ContextHint.thermalMessage(PowerManager.THERMAL_STATUS_NONE));
        assertEquals(R.string.hint_heat, ContextHint.thermalMessage(PowerManager.THERMAL_STATUS_LIGHT));
        assertEquals(R.string.hint_heat, ContextHint.thermalMessage(PowerManager.THERMAL_STATUS_MODERATE));
        for (int high : new int[]{PowerManager.THERMAL_STATUS_SEVERE, PowerManager.THERMAL_STATUS_CRITICAL,
                PowerManager.THERMAL_STATUS_EMERGENCY, PowerManager.THERMAL_STATUS_SHUTDOWN})
            assertEquals(R.string.hint_heat_high, ContextHint.thermalMessage(high));
        for (int unknown : new int[]{-1, 7, Integer.MAX_VALUE})
            assertEquals(R.string.hint_heat_unknown, ContextHint.thermalMessage(unknown));
    }

    @Test public void distinguishesTomorrowFromThePrivatePlanner() {
        examples(TOMORROW, "Ngày mai là thứ mấy?", "Mai ngày mấy tháng mấy vậy?",
                "Jovi, cho tôi hỏi ngày mai là ngày bao nhiêu", "What day is tomorrow?");
        examples(AGENDA, "Jovi, lịch ngày mai", "Ngày mai tôi có lịch gì không?", "Xem giúp mình lịch ngày mai",
                "Mai mình có cuộc hẹn nào?", "Tóm tắt lịch ngày mai", "Việc cần làm ngày mai",
                "Ngày mai mình cần làm gì?", "Ngày mai có lịch không?", "Mai tôi có việc gì cần làm không?",
                "Mình muốn xem lịch ngày mai", "Ngày mai mình có gì phải làm?", "What's on my calendar tomorrow?");
        for (String prompt : new String[]{"Mở sổ tay", "Open planner", "Lịch hôm nay"}) {
            assertNull(prompt, suggest(prompt));
            assertEquals(WorkspaceRequest.Target.PLANNER, WorkspaceRequest.parse(prompt).target());
        }
    }

    @Test public void tomorrowUsesALocalCalendarDayAtYearAndLeapBoundaries() {
        for (Locale locale : new Locale[]{Locale.US, Locale.forLanguageTag("vi-VN")}) {
            var format = DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale);
            assertEquals(LocalDate.of(2027, 1, 1).format(format),
                    ContextHint.tomorrow(LocalDate.of(2026, 12, 31), locale));
            assertEquals(LocalDate.of(2028, 2, 29).format(format),
                    ContextHint.tomorrow(LocalDate.of(2028, 2, 28), locale));
        }
    }

    @Test public void rejectsAmbiguityNegationAndCompoundRequests() {
        for (String phrase : new String[]{"Học", "Ngủ", "Học bài gì?", "Nóng quá", "Mây nóng", "Mày nóng",
                "Tôi nóng quá", "Trời nóng quá", "Ngày mai có nóng không?", "Ngày mai?", "Còn ngày mai?",
                "Mai 7 giờ nhớ gọi tôi dậy", "Đừng mở lịch ngày mai", "Ngày mai không có lịch",
                "Mình không muốn đi ngủ", "Mình chưa buồn ngủ", "Tôi không cần học bài", "Đừng hẹn giờ",
                "Máy không nóng", "Mình muốn học 0 phút", "Mình muốn học 1441 phút", "Mình muốn học 25 giờ", "Toi muon hoc bay gio", "Mình muốn học -2 phút",
                "Tôi muốn học 25 hoặc 30 phút", "Muốn đi ngủ rồi gọi mẹ", "Tôi muốn học và mở YouTube",
                "Máy nóng quá, giảm độ sáng", "Ngày mai có lịch gì và mấy giờ rồi", "Mình muốn học\nbật đèn",
                "Bạn muốn đi ngủ?", "Bạn muốn học bài?", "I do not need to study", "What is on my calendar tomorrow and today?"})
            assertNull(phrase, suggest(phrase));
    }

    @Test public void neverReinterpretsPrivateOrDictatedMaterial() {
        // A direct call must reject raw control characters. The session already normalizes
        // whitespace, so reject extra clauses there even across a line break.
        assertNull(NaturalPhrases.suggestion("Mình muốn học\nbài"));
        assertNull(suggest("Mình muốn học bài\nGửi tin nhắn"));
        assertNull(NaturalPhrases.suggestion(null));
        assertNull(NaturalPhrases.suggestion(" ".repeat(161) + "máy nóng quá"));
        for (String phrase : new String[]{"Ghi chú máy nóng quá", "Nhắn mẹ là con muốn đi ngủ", "Đọc lịch ngày mai của Mai",
                "Ngày mai tôi có lịch gì với bác sĩ?", "Dịch câu máy nóng quá", "Mật khẩu của tôi là học bài",
                "Mở ứng dụng Học bài", "Tìm lịch ngày mai", "Mình muốn học 123456 phút", "Lịch ngày mai mã OTP",
                "Mình muốn học\u200bbài", "Mình muốn học bài, số tài khoản 12345678", "Ghi chú lịch ngày mai",
                "Tìm video nhạc để học bài", "Nhắc tôi học bài", "Xác nhận", "Thực hiện"})
            assertNull(phrase, suggest(phrase));
        assertEquals("Máy nóng quá", WorkspaceRequest.parse("Ghi chú Máy nóng quá").draft());
    }
}

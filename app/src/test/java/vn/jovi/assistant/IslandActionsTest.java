package vn.jovi.assistant;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;
import static vn.jovi.assistant.ShortDialogue.Topic.*;

public class IslandActionsTest {
    @Test public void bothLanguagesUseOnlyReadOnlyTopics() {
        var session = new CommandSession();
        for (String phrase : List.of("Mấy giờ rồi", "What time is it"))
            assertEquals(TIME.query, session.resolvePanelTopic(phrase, 100));
        for (String phrase : List.of("Hôm nay là thứ mấy", "What day is it"))
            assertEquals(DATE.query, session.resolvePanelTopic(phrase, 100));
        for (String phrase : List.of("Pin còn bao nhiêu", "Battery level"))
            assertEquals(BATTERY.query, session.resolvePanelTopic(phrase, 100));
        assertFalse(session.hasPanelTopic(101));
        assertFalse(session.waiting());
    }

    @Test public void forecastShortcutsRequireTheWeatherRouteAndCity() {
        var session = new CommandSession();
        for (String phrase : List.of("Thời tiết hôm nay ở Hà Nội", "Thời tiết hôm nay ở Đà Nẵng",
                "Thời tiết hôm nay ở Hồ Chí Minh", "Weather in Hanoi today",
                "Weather in Ho Chi Minh City today", "Weather in Da Nang today")) {
            assertTrue(phrase, WebSummary.weather(phrase));
            assertFalse(phrase, WebSummary.extractCity(phrase).isBlank());
            assertNull(phrase, session.resolvePanelTopic(phrase, 100));
        }
    }
}

package vn.jovi.assistant;

import org.junit.Test;

import java.time.Instant;
import java.time.ZoneId;

import static org.junit.Assert.*;

public class ForecastDataTest {
    private static final ZoneId SAIGON = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    @Test public void usesTheCityCalendarAtMidnightAndAcrossTheNewYear() {
        Instant now = Instant.parse("2026-12-31T17:00:00Z");
        assertTrue(WebAnswers.validForecastDate(now.minusSeconds(1), SAIGON, "2026-12-31", 0));
        assertTrue(WebAnswers.validForecastDate(now, SAIGON, "2027-01-01", 0));
        assertTrue(WebAnswers.validForecastDate(now, SAIGON, "2027-01-03", 2));
        assertFalse(WebAnswers.validForecastDate(now, SAIGON, "2026-12-31", 0));
        assertTrue(WebAnswers.validForecastDate(now, NEW_YORK, "2026-12-31", 0));
        assertTrue(WebAnswers.validForecastDate(now, NEW_YORK, "2027-01-01", 1));
        assertFalse(WebAnswers.validForecastDate(now, NEW_YORK, "2027-01-01", 0));
    }

    @Test public void rejectsStaleAndShiftedDaysEvenIfTheDatesAreConsecutive() {
        Instant now = Instant.parse("2028-02-28T18:00:00Z");
        assertTrue(WebAnswers.validForecastDate(now, SAIGON, "2028-02-29", 0));
        assertTrue(WebAnswers.validForecastDate(now, SAIGON, "2028-03-01", 1));
        assertFalse(WebAnswers.validForecastDate(now, SAIGON, "2020-01-03", 1));
        assertFalse(WebAnswers.validForecastDate(now, SAIGON, "2028-02-29", 1));
        assertFalse(WebAnswers.validForecastDate(now, SAIGON, "2028-03-02", 1));
        assertFalse(WebAnswers.validForecastDate(now, SAIGON, 20280229, 0));
        assertFalse(WebAnswers.validForecastDate(now, SAIGON, null, 0));
    }

    @Test public void currentMeasurementsMustBeRecentAndOnTheRightDay() {
        Instant now = Instant.parse("2026-12-28T17:03:00Z");
        assertTrue(ForecastData.freshCurrent("2026-12-29T00:00", SAIGON, now));
        for (String bad : new String[]{"2026-12-28T23:59", "2026-12-29T00:15", "2026-12-29T00:00Z",
                "2026-12-29T24:00", "2026-02-29T00:00", "2026-12-29t00:00", null})
            assertFalse(bad, ForecastData.freshCurrent(bad, SAIGON, now));
        assertFalse(ForecastData.freshCurrent("2026-12-29T00:00", SAIGON, now.plusSeconds(3600)));
    }

    @Test public void daylightSavingSkipsAnHourAndRepeatsAnHour() {
        assertFalse(ForecastData.freshCurrent("2026-03-08T02:00", NEW_YORK, Instant.parse("2026-03-08T07:05:00Z")));
        assertTrue(ForecastData.freshCurrent("2026-11-01T01:15", NEW_YORK, Instant.parse("2026-11-01T05:20:00Z")));
        assertTrue(ForecastData.freshCurrent("2026-11-01T01:15", NEW_YORK, Instant.parse("2026-11-01T06:20:00Z")));
    }

    @Test public void refusesUnknownTimezonesOrUnrelatedForecastCoordinates() {
        assertEquals(SAIGON, ForecastData.zone("Asia/Ho_Chi_Minh"));
        for (Object bad : new Object[]{null, 25200, "", "Asia/Not_a_City", "+07:00", "PST"})
            assertNull(ForecastData.zone(bad));
        assertTrue(ForecastData.sameGrid(10.823, 106.6297, 10.790861, 106.6313));
        assertTrue(ForecastData.sameGrid(-16.0, 179.9, -16.1, -179.9));
        assertFalse(ForecastData.sameGrid(10.823, 106.6297, 21.02, 105.84));
        assertFalse(ForecastData.sameGrid(10.823, 106.6297, "10.8", 106.6));
        assertFalse(ForecastData.sameGrid(0, 180, 0, 180.01));
        assertFalse(ForecastData.sameGrid(0, 0, null, null));
    }

    @Test public void filtersFuzzyHitsAndRanksExactLocalizedNames() {
        assertEquals("Hanoi", ForecastData.searchName("Hà Nội", false));
        assertEquals("Ho Chi Minh City", ForecastData.searchName("TP.HCM", false));
        assertEquals("Hà Nội", ForecastData.searchName("Ha Noi", true));
        assertEquals("Mai Châu", ForecastData.searchName("Mai Chau", true));
        assertEquals("Hoàng Mai", ForecastData.searchName("Hoàng Mai", true));
        assertEquals(0, ForecastData.cityScore("Huế", "Huelva", false));
        assertEquals(0, ForecastData.cityScore("Vũng Tàu", "Sân bay Vũng Tàu", true));
        assertTrue(ForecastData.cityScore("Mai Châu", "Mai Châu", true)
                > ForecastData.cityScore("Mai Châu", "Mai Châu", false));
        assertTrue(ForecastData.cityScore("Mai Châu", "Mai Châu", true)
                > ForecastData.cityScore("Mai Châu", "Mai Chầu", true));
        for (String[] pair : new String[][]{{"Ho Chi Minh", "Thành phố Hồ Chí Minh"}, {"Đà Lạt", "Ðà Lạt"},
                {"Ha Noi", "Hanoi"}, {"London", "Luân Đôn"}, {"New York", "New York City"}})
            assertTrue(pair[0], ForecastData.cityScore(pair[0], pair[1], false) > 0);
    }
}

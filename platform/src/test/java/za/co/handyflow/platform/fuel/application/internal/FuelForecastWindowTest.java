package za.co.handyflow.platform.fuel.application.internal;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FuelForecastWindowTest {
    private static final Instant NOW = Instant.parse("2026-12-06T10:00:00Z");

    @Test
    void anOldTankUsesTheWholeLookback() {
        assertEquals(30, FuelService.forecastWindowDays(NOW.minus(200, ChronoUnit.DAYS), NOW, 30));
    }

    @Test
    void aTankFiveDaysOldAveragesOverFiveDays() {
        assertEquals(5, FuelService.forecastWindowDays(NOW.minus(5, ChronoUnit.DAYS), NOW, 30));
    }

    @Test
    void aTankCreatedTodayNeverDividesByZero() {
        assertEquals(1, FuelService.forecastWindowDays(NOW.minus(2, ChronoUnit.HOURS), NOW, 30));
    }

    @Test
    void historyNeedsAWeekFromTheFirstOutflow() {
        assertEquals(false, FuelService.enoughForecastHistory(null, NOW));
        assertEquals(false, FuelService.enoughForecastHistory(NOW.minus(6, ChronoUnit.DAYS), NOW));
        assertEquals(true, FuelService.enoughForecastHistory(NOW.minus(7, ChronoUnit.DAYS), NOW));
    }

    @Test
    void anUnknownCreationDateKeepsTheOldBehaviour() {
        assertEquals(30, FuelService.forecastWindowDays(null, NOW, 30));
    }
}

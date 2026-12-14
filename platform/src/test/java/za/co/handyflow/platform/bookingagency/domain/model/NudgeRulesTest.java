package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NudgeRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-14T08:00:00Z"); // 10:00 in South Africa
    private static final LocalDateTime FAR = LocalDateTime.of(2026, 12, 20, 10, 0);

    @Test void firstNudgeAfter24Hours() {
        assertTrue(NudgeRules.due("PENDING", 0, NOW.minusSeconds(25 * 3600), null, FAR, "Africa/Johannesburg", NOW));
    }
    @Test void notBefore24Hours() {
        assertFalse(NudgeRules.due("PENDING", 0, NOW.minusSeconds(20 * 3600), null, FAR, "Africa/Johannesburg", NOW));
    }
    @Test void secondNudgeCountsFromTheFirst() {
        assertFalse(NudgeRules.due("PENDING", 1, NOW.minusSeconds(80 * 3600), NOW.minusSeconds(10 * 3600), FAR, "Africa/Johannesburg", NOW));
        assertTrue(NudgeRules.due("PENDING", 1, NOW.minusSeconds(80 * 3600), NOW.minusSeconds(25 * 3600), FAR, "Africa/Johannesburg", NOW));
    }
    @Test void atMostTwo() {
        assertFalse(NudgeRules.due("PENDING", 2, NOW.minusSeconds(200 * 3600), NOW.minusSeconds(50 * 3600), FAR, "Africa/Johannesburg", NOW));
    }
    @Test void onlyWaitingBookings() {
        assertFalse(NudgeRules.due("CONFIRMED", 0, NOW.minusSeconds(30 * 3600), null, FAR, "Africa/Johannesburg", NOW));
    }
    @Test void notWhenTheBookingIsTooClose() {
        assertFalse(NudgeRules.due("PENDING", 0, NOW.minusSeconds(30 * 3600), null, LocalDateTime.of(2026, 12, 14, 11, 30), "Africa/Johannesburg", NOW));
        assertFalse(NudgeRules.due("PENDING", 0, NOW.minusSeconds(30 * 3600), null, LocalDateTime.of(2026, 12, 14, 9, 0), "Africa/Johannesburg", NOW));
    }
    @Test void badZoneFallsBackToSa() {
        assertTrue(NudgeRules.due("PENDING", 0, NOW.minusSeconds(30 * 3600), null, FAR, "nonsense", NOW));
    }
}

package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class CpaNoticeCalculatorTest {
    private final SaCalendar cal = SaCalendar.standard();
    private final LocalDate end = LocalDate.of(2027, 6, 30);

    @Test
    void the_expiry_notice_window_is_80_to_40_business_days_before_the_end() {
        CpaNoticeCalculator.Window w = CpaNoticeCalculator.expiryWindow(end, cal);
        assertEquals(LocalDate.of(2027, 3, 3), w.earliest());
        assertEquals(LocalDate.of(2027, 5, 4), w.latest());
        assertEquals(80, cal.between(w.earliest(), end));
        assertEquals(81, cal.between(w.earliest().minusDays(1), end));
        assertEquals(40, cal.between(w.latest(), end));
        assertEquals(39, cal.between(w.latest().plusDays(1), end));
    }

    @Test
    void timing_is_too_early_in_window_or_too_late() {
        assertEquals(CpaNoticeCalculator.Timing.TOO_EARLY, CpaNoticeCalculator.timing(LocalDate.of(2027, 3, 2), end, cal));
        assertEquals(CpaNoticeCalculator.Timing.IN_WINDOW, CpaNoticeCalculator.timing(LocalDate.of(2027, 3, 3), end, cal));
        assertEquals(CpaNoticeCalculator.Timing.IN_WINDOW, CpaNoticeCalculator.timing(LocalDate.of(2027, 5, 4), end, cal));
        assertEquals(CpaNoticeCalculator.Timing.TOO_LATE, CpaNoticeCalculator.timing(LocalDate.of(2027, 5, 5), end, cal));
        assertEquals(CpaNoticeCalculator.Timing.TOO_LATE, CpaNoticeCalculator.timing(LocalDate.of(2027, 6, 29), end, cal));
    }

    @Test
    void the_window_moves_with_easter_and_with_the_festive_break() {
        // Easter weekend (26-29 March 2027) falls inside the count, so the window starts a few days later than a plain 16-week count would
        CpaNoticeCalculator.Window w = CpaNoticeCalculator.expiryWindow(end, cal);
        assertTrue(w.contains(LocalDate.of(2027, 4, 15)));
        assertFalse(w.contains(LocalDate.of(2027, 3, 2)));
        // a lease ending 28 Feb 2027: the count runs back through 16 Dec - 1 Jan
        LocalDate feb = LocalDate.of(2027, 2, 28);
        CpaNoticeCalculator.Window plain = CpaNoticeCalculator.expiryWindow(feb, cal);
        CpaNoticeCalculator.Window festive = CpaNoticeCalculator.expiryWindow(feb, cal.withFestiveClosure());
        assertTrue(festive.earliest().isBefore(plain.earliest()), "skipping the festive break pushes the earliest date back");
    }

    @Test
    void tenant_cancellation_and_breach_remedy_are_20_business_days() {
        assertEquals(LocalDate.of(2027, 1, 14), CpaNoticeCalculator.tenantCancellationDate(LocalDate.of(2026, 12, 14), cal));
        assertEquals(LocalDate.of(2027, 4, 21), CpaNoticeCalculator.remedyDeadline(LocalDate.of(2027, 3, 22), cal));
    }

    @Test
    void business_days_left_in_the_window() {
        CpaNoticeCalculator.Window w = CpaNoticeCalculator.expiryWindow(end, cal);
        assertEquals(1, CpaNoticeCalculator.businessDaysLeftInWindow(w.latest(), end, cal) >= 1 ? 1 : 0);
        assertTrue(CpaNoticeCalculator.businessDaysLeftInWindow(w.latest().plusDays(3), end, cal) <= 0);
        assertTrue(CpaNoticeCalculator.businessDaysLeftInWindow(w.earliest(), end, cal) > 30);
    }
}

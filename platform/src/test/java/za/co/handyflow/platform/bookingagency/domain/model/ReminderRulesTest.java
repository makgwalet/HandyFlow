package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class ReminderRulesTest {

    // 2026-12-14 06:00 UTC = 08:00 in South Africa
    private static final Instant NOW = Instant.parse("2026-12-14T06:00:00Z");
    private static final Instant OLD = Instant.parse("2026-12-10T06:00:00Z");
    private static final String SA = "Africa/Johannesburg";

    private static boolean booking(String status, String email, Instant sent, LocalDateTime start, Instant created, String tz) {
        return ReminderRules.bookingDue(status, email, sent, start, created, tz, NOW);
    }

    @Test void bookingTomorrowMorningIsDue() {
        assertTrue(booking("CONFIRMED", "a@b.co", null, LocalDateTime.of(2026, 12, 15, 7, 0), OLD, SA));
    }

    @Test void bookingMoreThan24HoursAwayWaits() {
        assertFalse(booking("CONFIRMED", "a@b.co", null, LocalDateTime.of(2026, 12, 15, 8, 1), OLD, SA));
        assertTrue(booking("CONFIRMED", "a@b.co", null, LocalDateTime.of(2026, 12, 15, 8, 0), OLD, SA));
    }

    @Test void bookingStartingInUnderTwoHoursIsLeftAlone() {
        assertFalse(booking("CONFIRMED", "a@b.co", null, LocalDateTime.of(2026, 12, 14, 9, 30), OLD, SA));
        assertTrue(booking("CONFIRMED", "a@b.co", null, LocalDateTime.of(2026, 12, 14, 10, 30), OLD, SA));
    }

    @Test void pastBookingIsNeverDue() {
        assertFalse(booking("CONFIRMED", "a@b.co", null, LocalDateTime.of(2026, 12, 14, 7, 0), OLD, SA));
    }

    @Test void onlyConfirmedWithEmailAndNoReminderYet() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 15, 7, 0);
        assertFalse(booking("CANCELLED", "a@b.co", null, start, OLD, SA));
        assertFalse(booking("COMPLETED", "a@b.co", null, start, OLD, SA));
        assertFalse(booking("CONFIRMED", null, null, start, OLD, SA));
        assertFalse(booking("CONFIRMED", "  ", null, start, OLD, SA));
        assertFalse(booking("CONFIRMED", "a@b.co", NOW.minusSeconds(60), start, OLD, SA));
    }

    @Test void bookingMadeInTheLastTwelveHoursGetsNoReminder() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 15, 7, 0);
        assertFalse(booking("CONFIRMED", "a@b.co", null, start, NOW.minusSeconds(3600), SA));
        assertTrue(booking("CONFIRMED", "a@b.co", null, start, NOW.minusSeconds(13 * 3600), SA));
    }

    @Test void clientClockIsUsed() {
        // 08:00 in SA is 19:00 the evening before in Los Angeles (UTC-8 in December), so a 16 Dec 02:00 booking there is 31 hours away; 15 Dec 10:00 is 15 hours away.
        assertFalse(booking("CONFIRMED", "a@b.co", null, LocalDateTime.of(2026, 12, 16, 2, 0), OLD, "America/Los_Angeles"));
        assertTrue(booking("CONFIRMED", "a@b.co", null, LocalDateTime.of(2026, 12, 14, 21, 0), OLD, "America/Los_Angeles"));
    }

    @Test void badTimezoneFallsBackToSouthAfrica() {
        assertEquals(ReminderRules.SA, ReminderRules.zone("Nowhere/Land"));
        assertEquals(ReminderRules.SA, ReminderRules.zone(null));
        assertEquals(ReminderRules.SA, ReminderRules.zone(" "));
        assertTrue(booking("CONFIRMED", "a@b.co", null, LocalDateTime.of(2026, 12, 15, 7, 0), OLD, "Nowhere/Land"));
    }

    private static boolean invoice(String status, String total, String paid, LocalDate due, int count, LocalDate last, LocalDate today) {
        return ReminderRules.invoiceDue(status, new BigDecimal(total), new BigDecimal(paid), due, count, last, today);
    }

    private static final LocalDate DUE = LocalDate.of(2026, 12, 1);

    @Test void firstInvoiceReminderComesThreeDaysAfterDue() {
        assertFalse(invoice("OVERDUE", "100", "0", DUE, 0, null, LocalDate.of(2026, 12, 3)));
        assertTrue(invoice("OVERDUE", "100", "0", DUE, 0, null, LocalDate.of(2026, 12, 4)));
        assertTrue(invoice("SENT", "100", "0", DUE, 0, null, LocalDate.of(2026, 12, 14)));
    }

    @Test void nextInvoiceRemindersAreSevenDaysApart() {
        LocalDate last = LocalDate.of(2026, 12, 4);
        assertFalse(invoice("OVERDUE", "100", "0", DUE, 1, last, LocalDate.of(2026, 12, 10)));
        assertTrue(invoice("OVERDUE", "100", "0", DUE, 1, last, LocalDate.of(2026, 12, 11)));
    }

    @Test void atMostThreeInvoiceReminders() {
        assertFalse(invoice("OVERDUE", "100", "0", DUE, 3, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 30)));
    }

    @Test void paidDraftVoidOrFullyPaidInvoicesAreNeverChased() {
        LocalDate today = LocalDate.of(2026, 12, 14);
        assertFalse(invoice("PAID", "100", "100", DUE, 0, null, today));
        assertFalse(invoice("DRAFT", "100", "0", DUE, 0, null, today));
        assertFalse(invoice("VOID", "100", "0", DUE, 0, null, today));
        assertFalse(invoice("PARTIAL", "100", "100", DUE, 0, null, today));
        assertTrue(invoice("PARTIAL", "100", "40", DUE, 0, null, today));
    }

    @Test void stageIsOneTwoThree() {
        assertEquals(1, ReminderRules.stage(0));
        assertEquals(2, ReminderRules.stage(1));
        assertEquals(3, ReminderRules.stage(2));
        assertEquals(3, ReminderRules.stage(7));
        assertEquals(1, ReminderRules.stage(-1));
    }
}

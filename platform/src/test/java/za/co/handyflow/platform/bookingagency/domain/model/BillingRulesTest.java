package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.BillingRules.ExtraLine;
import za.co.handyflow.platform.bookingagency.domain.model.BillingRules.Line;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BillingRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void pureRetainerIsOneLine() {
        List<Line> l = BillingRules.lines("December 2026", d("2500"), null, null, 340, null);
        assertEquals(1, l.size());
        assertEquals("Booking management retainer, December 2026", l.get(0).description());
        assertEquals(d("2500.00"), BillingRules.subtotal(l));
    }

    @Test void bookingsAboveIncludedAreCharged() {
        List<Line> l = BillingRules.lines("December 2026", d("2500"), 100, d("12.50"), 123, null);
        assertEquals(2, l.size());
        assertTrue(l.get(0).description().contains("includes 100 bookings"));
        assertEquals(d("23"), l.get(1).quantity());
        assertEquals(d("287.50"), l.get(1).amount());
        assertEquals(d("2787.50"), BillingRules.subtotal(l));
        assertTrue(l.get(1).description().contains("123 booked, 100 included"));
    }

    @Test void atOrBelowIncludedChargesNothingExtra() {
        assertEquals(1, BillingRules.lines("M", d("2500"), 100, d("12.50"), 100, null).size());
        assertEquals(1, BillingRules.lines("M", d("2500"), 100, d("12.50"), 3, null).size());
    }

    @Test void noFeeMeansNoExtraChargeHoweverManyBookings() {
        assertEquals(0, BillingRules.extraBookings(10, null, 500));
        assertEquals(0, BillingRules.extraBookings(10, BigDecimal.ZERO, 500));
        assertEquals(1, BillingRules.lines("M", d("2500"), 10, BigDecimal.ZERO, 500, null).size());
    }

    @Test void feeWithoutIncludedChargesEveryBooking() {
        List<Line> l = BillingRules.lines("M", null, null, d("10"), 7, null);
        assertEquals(1, l.size());
        assertEquals(d("70.00"), BillingRules.subtotal(l));
        assertFalse(l.get(0).description().contains("included"));
    }

    @Test void oneIncludedBookingIsSingular() {
        assertTrue(BillingRules.lines("M", d("100"), 1, d("5"), 1, null).get(0).description().contains("includes 1 booking)"));
    }

    @Test void extraLinesAreAddedAndRounded() {
        var extras = List.of(new ExtraLine(" Setup fee ", d("1"), d("500")), new ExtraLine("Call-out", d("2.5"), d("33.33")));
        List<Line> l = BillingRules.lines("M", d("1000"), null, null, 0, extras);
        assertEquals(3, l.size());
        assertEquals("Setup fee", l.get(1).description());
        assertEquals(d("83.33"), l.get(2).amount());
        assertEquals(d("1583.33"), BillingRules.subtotal(l));
    }

    @Test void aDiscountLineIsAllowedWhileTheTotalStaysPositive() {
        var extras = List.of(new ExtraLine("Loyalty discount", d("1"), d("-200")));
        List<Line> l = BillingRules.lines("M", d("1000"), null, null, 0, extras);
        assertNull(BillingRules.extrasProblem(extras));
        assertNull(BillingRules.problem(l));
        assertEquals(d("800.00"), BillingRules.subtotal(l));
        assertNotNull(BillingRules.problem(BillingRules.lines("M", d("100"), null, null, 0, List.of(new ExtraLine("x", d("1"), d("-100"))))));
    }

    @Test void nothingToInvoiceIsRefused() {
        assertNotNull(BillingRules.problem(BillingRules.lines("M", null, null, null, 50, null)));
        assertNotNull(BillingRules.problem(BillingRules.lines("M", BigDecimal.ZERO, 5, BigDecimal.ZERO, 50, null)));
    }

    @Test void badExtraLinesAreRefused() {
        assertNotNull(BillingRules.extrasProblem(List.of(new ExtraLine(" ", d("1"), d("1")))));
        assertNotNull(BillingRules.extrasProblem(List.of(new ExtraLine("x", d("0"), d("1")))));
        assertNotNull(BillingRules.extrasProblem(List.of(new ExtraLine("x", d("-1"), d("1")))));
        assertNotNull(BillingRules.extrasProblem(List.of(new ExtraLine("x", d("1"), null))));
        assertNotNull(BillingRules.extrasProblem(List.of(new ExtraLine("x".repeat(201), d("1"), d("1")))));
        assertNotNull(BillingRules.extrasProblem(List.of(new ExtraLine("x", d("1"), d("99999999")))));
        assertNull(BillingRules.extrasProblem(null));
        assertNull(BillingRules.extrasProblem(List.of()));
    }

    @Test void tooManyExtraLinesAreRefused() {
        var many = new java.util.ArrayList<ExtraLine>();
        for (int i = 0; i < 21; i++) many.add(new ExtraLine("x", d("1"), d("1")));
        assertNotNull(BillingRules.extrasProblem(many));
        many.remove(0);
        assertNull(BillingRules.extrasProblem(many));
    }

    @Test void descriptionNamesRetainerOnlyWhenThereIsOne() {
        assertEquals("Booking management retainer, May 2026", BillingRules.description(true, "May 2026"));
        assertEquals("Booking services, May 2026", BillingRules.description(false, "May 2026"));
    }

    // ---- contacts handled (from the interaction log) ----

    private static BillingRules.InteractionTerms terms(Integer inc, String fee, String minute) {
        return new BillingRules.InteractionTerms(inc, fee == null ? null : d(fee), minute == null ? null : d(minute));
    }

    @Test void contactsAboveTheIncludedNumberAreBilled() {
        List<Line> l = BillingRules.lines("December 2026", d("2500"), null, null, 0, terms(100, "8.50", null), new BillingRules.InteractionUsage(130, 0), null);
        assertEquals(2, l.size());
        Line c = l.get(1);
        assertEquals("contact", c.unit());
        assertEquals(0, d("30").compareTo(c.quantity()));
        assertEquals(0, d("255.00").compareTo(c.amount()));
        assertTrue(c.description().contains("130 handled, 100 included"), c.description());
    }
    @Test void noContactLineWhenWithinTheIncludedNumberOrNoFee() {
        assertEquals(1, BillingRules.lines("M", d("2500"), null, null, 0, terms(100, "8.50", null), new BillingRules.InteractionUsage(100, 0), null).size());
        assertEquals(1, BillingRules.lines("M", d("2500"), null, null, 0, terms(0, "0", null), new BillingRules.InteractionUsage(500, 0), null).size());
        assertEquals(1, BillingRules.lines("M", d("2500"), null, null, 0, terms(null, null, null), new BillingRules.InteractionUsage(500, 6000), null).size());
        assertEquals(1, BillingRules.lines("M", d("2500"), null, null, 0, null, null, null).size());
    }
    @Test void everyContactIsBilledWhenNothingIsIncluded() {
        List<Line> l = BillingRules.lines("M", null, null, null, 0, terms(null, "10", null), new BillingRules.InteractionUsage(7, 0), null);
        assertEquals(1, l.size());
        assertEquals(0, d("70.00").compareTo(l.get(0).amount()));
        assertFalse(l.get(0).description().contains("included"), l.get(0).description());
    }
    @Test void minutesAreBilledRoundedUp() {
        assertEquals(0, BillingRules.minutes(0));
        assertEquals(1, BillingRules.minutes(1));
        assertEquals(1, BillingRules.minutes(60));
        assertEquals(2, BillingRules.minutes(61));
        List<Line> l = BillingRules.lines("M", null, null, null, 0, terms(null, null, "2.50"), new BillingRules.InteractionUsage(3, 3 * 125), null);
        assertEquals(1, l.size());
        Line m = l.get(0);
        assertEquals("minute", m.unit());
        assertEquals(0, d("7").compareTo(m.quantity()));
        assertEquals(0, d("17.50").compareTo(m.amount()));
        assertTrue(m.description().contains("7 minutes"), m.description());
    }
    @Test void contactsAndMinutesAndBookingsTogether() {
        List<Line> l = BillingRules.lines("M", d("1000"), 10, d("5"), 12, terms(50, "4", "1"), new BillingRules.InteractionUsage(60, 600), null);
        assertEquals(4, l.size());
        assertEquals(0, d("1000.00").add(d("10")).add(d("40")).add(d("10")).compareTo(BillingRules.subtotal(l)));
    }
    @Test void onlyPayingClientsNeedTheLogRead() {
        assertFalse(BillingRules.needsInteractions(null));
        assertFalse(BillingRules.needsInteractions(terms(10, null, null)));
        assertFalse(BillingRules.needsInteractions(terms(10, "0", "0")));
        assertTrue(BillingRules.needsInteractions(terms(null, "1", null)));
        assertTrue(BillingRules.needsInteractions(terms(null, null, "1")));
    }
}

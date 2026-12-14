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
}

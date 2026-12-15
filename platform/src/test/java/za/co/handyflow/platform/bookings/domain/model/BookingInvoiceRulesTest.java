package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;

class BookingInvoiceRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void aCompletedBookingWithACustomerAndPriceCanBeInvoiced() {
        assertTrue(BookingInvoiceRules.check("COMPLETED", true, d("350"), null, false).isEmpty());
    }
    @Test void refusalsSayWhy() {
        assertEquals("ALREADY_INVOICED", BookingInvoiceRules.check("COMPLETED", true, d("350"), null, true).get().code());
        assertEquals("NOT_FINISHED", BookingInvoiceRules.check("CONFIRMED", true, d("350"), null, false).get().code());
        assertEquals("NOT_FINISHED", BookingInvoiceRules.check("CANCELLED", true, d("350"), null, false).get().code());
        assertEquals("NO_CUSTOMER", BookingInvoiceRules.check("COMPLETED", false, d("350"), null, false).get().code());
        assertEquals("NO_PRICE", BookingInvoiceRules.check("COMPLETED", true, d("0"), null, false).get().code());
        assertEquals("NO_PRICE", BookingInvoiceRules.check("COMPLETED", true, null, null, false).get().code());
    }
    @Test void aNoShowNeedsAFee() {
        assertEquals("NO_FEE", BookingInvoiceRules.check("NO_SHOW", true, d("350"), null, false).get().code());
        assertEquals("NO_FEE", BookingInvoiceRules.check("NO_SHOW", true, d("350"), d("0"), false).get().code());
        assertTrue(BookingInvoiceRules.check("NO_SHOW", true, d("350"), d("100"), false).isEmpty());
        assertEquals("FEE_TOO_BIG", BookingInvoiceRules.check("NO_SHOW", true, d("350"), d("2000000"), false).get().code());
    }
    @Test void aCompletedBookingIgnoresAnyFee() {
        assertTrue(BookingInvoiceRules.check("COMPLETED", true, d("350"), d("0"), false).isEmpty());
    }
    @Test void vatExclusivePricesStayAsTheyAre() {
        assertEquals(d("350.00"), BookingInvoiceRules.netPrice(d("350"), false, d("15")));
    }
    @Test void vatInclusivePricesHaveTheVatTakenOut() {
        assertEquals(d("100.00"), BookingInvoiceRules.netPrice(d("115"), true, d("15")));
        assertEquals(d("350.00"), BookingInvoiceRules.netPrice(d("402.50"), true, d("15")));
    }
    @Test void aNonRegisteredBusinessChargesThePriceAsIs() {
        assertEquals(d("350.00"), BookingInvoiceRules.netPrice(d("350"), true, d("0")));
        assertEquals(d("350.00"), BookingInvoiceRules.netPrice(d("350"), true, null));
    }
    @Test void theInvoiceTotalMatchesThePriceWheneverACentCanMakeItSo() {
        for (int cents = 1000; cents <= 20000; cents += 7) {
            BigDecimal price = BigDecimal.valueOf(cents, 2);
            BigDecimal net = BookingInvoiceRules.netPrice(price, true, d("15"));
            BigDecimal vat = net.multiply(d("15")).movePointLeft(2).setScale(2, java.math.RoundingMode.HALF_UP);
            BigDecimal diff = net.add(vat).subtract(price).abs();
            assertTrue(diff.compareTo(new BigDecimal("0.01")) <= 0, "price " + price + " gave total " + net.add(vat));
        }
    }
    @Test void lineDescriptionReadsNaturally() {
        assertEquals("Haircut with Nomsa, Tue 15 Dec 2026 09:00 (BK-2026-00043)",
                BookingInvoiceRules.lineDescription("Haircut", "Nomsa", LocalDate.of(2026, 12, 15), LocalTime.of(9, 0), "BK-2026-00043", false));
        assertEquals("No-show fee: Haircut, Tue 15 Dec 2026 09:05 (BK1)",
                BookingInvoiceRules.lineDescription("Haircut", null, LocalDate.of(2026, 12, 15), LocalTime.of(9, 5), "BK1", true));
        assertEquals("Appointment, Tue 15 Dec 2026 09:00 (BK1)",
                BookingInvoiceRules.lineDescription(" ", "", LocalDate.of(2026, 12, 15), LocalTime.of(9, 0), "BK1", false));
    }
}

package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.CreditMoveRules.Part;
import za.co.handyflow.platform.bookingagency.domain.model.CreditMoveRules.Source;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CreditMoveRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

    @Test void anInvoiceHoldsCreditWhenItIsOverpaid() {
        assertEquals(d("40"), CreditMoveRules.creditHeld("PAID", d("-40")));
        assertEquals(d("0"), CreditMoveRules.creditHeld("PAID", d("0")));
        assertEquals(d("0"), CreditMoveRules.creditHeld("SENT", d("25")));
        assertEquals(d("0"), CreditMoveRules.creditHeld("VOID", d("-40")));
        assertEquals(d("0"), CreditMoveRules.creditHeld("PAID", null));
    }

    @Test void onlyOwedInvoicesTakeCredit() {
        assertTrue(CreditMoveRules.canTake("SENT", d("10")));
        assertTrue(CreditMoveRules.canTake("PARTIAL", d("10")));
        assertTrue(CreditMoveRules.canTake("OVERDUE", d("10")));
        assertFalse(CreditMoveRules.canTake("PAID", d("10")));
        assertFalse(CreditMoveRules.canTake("DRAFT", d("10")));
        assertFalse(CreditMoveRules.canTake("VOID", d("10")));
        assertFalse(CreditMoveRules.canTake("SENT", d("0")));
    }

    @Test void problemsAreCaughtInOrder() {
        assertNull(CreditMoveRules.problem("SENT", d("100"), d("60"), d("60")));
        assertNull(CreditMoveRules.problem("OVERDUE", d("100"), d("200"), d("100")));
        assertEquals("INVOICE_VOID", CreditMoveRules.problem("VOID", d("100"), d("60"), d("10")));
        assertEquals("NOTHING_OWED", CreditMoveRules.problem("PAID", d("0"), d("60"), d("10")));
        assertEquals("NO_CREDIT", CreditMoveRules.problem("SENT", d("100"), d("0"), d("10")));
        assertEquals("NO_CREDIT", CreditMoveRules.problem("SENT", d("100"), null, d("10")));
        assertEquals("AMOUNT_INVALID", CreditMoveRules.problem("SENT", d("100"), d("60"), d("0")));
        assertEquals("AMOUNT_INVALID", CreditMoveRules.problem("SENT", d("100"), d("60"), d("1.005")));
        assertEquals("AMOUNT_INVALID", CreditMoveRules.problem("SENT", d("100"), d("60"), null));
        assertEquals("OVER_BALANCE", CreditMoveRules.problem("SENT", d("50"), d("60"), d("50.01")));
        assertEquals("OVER_CREDIT", CreditMoveRules.problem("SENT", d("100"), d("60"), d("60.01")));
    }

    @Test void everyProblemHasWords() {
        for (String c : new String[]{"INVOICE_VOID", "NOTHING_OWED", "NO_CREDIT", "AMOUNT_INVALID", "OVER_BALANCE", "OVER_CREDIT"})
            assertFalse(CreditMoveRules.message(c, d("5"), d("6")).startsWith("That credit cannot"), c);
        assertTrue(CreditMoveRules.message("OVER_CREDIT", d("5"), d("6.50")).contains("6.50"));
    }

    @Test void creditIsTakenOldestFirstAndAddsUp() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        List<Part> parts = CreditMoveRules.allocate(List.of(new Source(a, d("30")), new Source(b, d("0")), new Source(c, d("50"))), d("45.50"));
        assertEquals(2, parts.size());
        assertEquals(a, parts.get(0).invoiceId());
        assertEquals(d("30"), parts.get(0).amount());
        assertEquals(c, parts.get(1).invoiceId());
        assertEquals(d("15.50"), parts.get(1).amount());
        assertEquals(d("45.50"), parts.stream().map(Part::amount).reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Test void takingLessThanTheFirstSourceUsesOnlyIt() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        List<Part> parts = CreditMoveRules.allocate(List.of(new Source(a, d("30")), new Source(b, d("50"))), d("10"));
        assertEquals(1, parts.size());
        assertEquals(d("10"), parts.get(0).amount());
    }

    @Test void statusAfterAMove() {
        // paid invoice that gave away its extra credit stays paid
        assertEquals("PAID", CreditMoveRules.statusAfterMove("PAID", d("0"), d("100"), d("-40"), TODAY.minusDays(30), TODAY));
        // an invoice fully covered by credit is paid
        assertEquals("PAID", CreditMoveRules.statusAfterMove("SENT", d("0"), d("0"), d("100"), TODAY.plusDays(5), TODAY));
        // part covered: part paid, or overdue once due
        assertEquals("PARTIAL", CreditMoveRules.statusAfterMove("SENT", d("60"), d("0"), d("40"), TODAY.plusDays(5), TODAY));
        assertEquals("OVERDUE", CreditMoveRules.statusAfterMove("PARTIAL", d("60"), d("0"), d("40"), TODAY.minusDays(1), TODAY));
    }
}

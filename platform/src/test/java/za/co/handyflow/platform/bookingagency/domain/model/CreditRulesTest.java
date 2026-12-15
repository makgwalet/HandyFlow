package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.CreditRules.Split;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class CreditRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void aPaidInvoiceCanBeCreditedAndTheMoneyBecomesCreditOnAccount() {
        // creditable is the total less credit notes already made, whatever was paid
        assertNull(CreditRules.problem("PAID", d("1000"), d("1000"), "Service was down"));
        assertNull(CreditRules.problem("PAID", d("400"), d("150"), "Goodwill"));
        assertEquals("OVER_CREDIT", CreditRules.problem("PAID", d("400"), d("400.01"), "Goodwill"));
    }

    @Test void anInvoiceCreditedInFullCannotBeCreditedAgain() {
        assertEquals("NOTHING_OWED", CreditRules.problem("PAID", d("0"), d("10"), "Because"));
        assertEquals("NOTHING_OWED", CreditRules.problem("CREDITED", d("500"), d("10"), "Because"));
        assertTrue(CreditRules.message("NOTHING_OWED", d("0")).contains("credited in full"));
    }

    @Test void aSentInvoiceCanBeCreditedUpToWhatIsStillOwed() {
        assertNull(CreditRules.problem("SENT", d("1000"), d("1000"), "Service was down"));
        assertNull(CreditRules.problem("OVERDUE", d("1000"), d("0.01"), "Goodwill"));
        assertNull(CreditRules.problem("PARTIAL", d("400"), d("400"), "Agreed discount"));
        assertEquals("OVER_CREDIT", CreditRules.problem("SENT", d("1000"), d("1000.01"), "Service was down"));
    }

    @Test void draftVoidAndFullyCreditedInvoicesCannotBeCredited() {
        assertEquals("INVOICE_NOT_SENT", CreditRules.problem("DRAFT", d("100"), d("10"), "Because"));
        assertEquals("INVOICE_VOID", CreditRules.problem("VOID", d("100"), d("10"), "Because"));
        assertEquals("NOTHING_OWED", CreditRules.problem("CREDITED", d("0"), d("10"), "Because"));
        assertEquals("NOTHING_OWED", CreditRules.problem("SENT", d("0"), d("10"), "Because"));
    }

    @Test void amountAndReasonAreChecked() {
        assertEquals("AMOUNT_INVALID", CreditRules.problem("SENT", d("100"), null, "Because"));
        assertEquals("AMOUNT_INVALID", CreditRules.problem("SENT", d("100"), d("0"), "Because"));
        assertEquals("AMOUNT_INVALID", CreditRules.problem("SENT", d("100"), d("-5"), "Because"));
        assertEquals("AMOUNT_INVALID", CreditRules.problem("SENT", d("100"), d("1.005"), "Because"));
        assertEquals("REASON_REQUIRED", CreditRules.problem("SENT", d("100"), d("10"), null));
        assertEquals("REASON_REQUIRED", CreditRules.problem("SENT", d("100"), d("10"), " a "));
        assertEquals("REASON_TOO_LONG", CreditRules.problem("SENT", d("100"), d("10"), "x".repeat(501)));
    }

    @Test void everyProblemHasWords() {
        for (String c : new String[]{"INVOICE_VOID", "INVOICE_NOT_SENT", "NOTHING_OWED", "AMOUNT_INVALID", "OVER_CREDIT", "REASON_REQUIRED", "REASON_TOO_LONG"})
            assertFalse(CreditRules.message(c, d("5")).startsWith("That credit cannot"), c);
        assertTrue(CreditRules.message("OVER_CREDIT", d("250.00")).contains("250.00"));
    }

    @Test void vatIsSplitInTheInvoicesProportion() {
        // invoice 1150.00 = 1000 + 150 VAT; credit 575 is half
        Split s = CreditRules.split(d("1150.00"), d("150.00"), BigDecimal.ZERO, BigDecimal.ZERO, d("575.00"));
        assertEquals(d("75.00"), s.vat());
        assertEquals(d("500.00"), s.subtotal());
    }

    @Test void noVatMeansNoVatOnTheCredit() {
        Split s = CreditRules.split(d("1000.00"), d("0.00"), BigDecimal.ZERO, BigDecimal.ZERO, d("300.00"));
        assertEquals(d("0"), s.vat().stripTrailingZeros().scale() == 0 ? d("0") : s.vat());
        assertEquals(d("300.00"), s.subtotal());
    }

    @Test void theLastCreditTakesWhatIsLeftSoTheyAddUpExactly() {
        BigDecimal total = d("100.00"), vat = d("13.04");
        BigDecimal c1 = d("33.33");
        Split s1 = CreditRules.split(total, vat, BigDecimal.ZERO, BigDecimal.ZERO, c1);
        BigDecimal c2 = d("33.33");
        Split s2 = CreditRules.split(total, vat, c1, s1.vat(), c2);
        BigDecimal c3 = total.subtract(c1).subtract(c2);
        Split s3 = CreditRules.split(total, vat, c1.add(c2), s1.vat().add(s2.vat()), c3);
        assertEquals(vat, s1.vat().add(s2.vat()).add(s3.vat()));
        assertEquals(total.subtract(vat), s1.subtotal().add(s2.subtotal()).add(s3.subtotal()));
    }

    @Test void vatNeverExceedsTheCreditOrGoesNegative() {
        Split s = CreditRules.split(d("10.00"), d("10.00"), d("5.00"), d("9.00"), d("5.00"));
        assertTrue(s.vat().compareTo(d("5.00")) <= 0);
        assertTrue(s.subtotal().signum() >= 0);
    }

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 14);

    @Test void fullyCreditedWithNothingPaidIsCredited() {
        assertEquals("CREDITED", CreditRules.statusAfterCredit("SENT", d("100"), d("0"), d("100"), TODAY.plusDays(5), TODAY));
        assertEquals("CREDITED", CreditRules.statusAfterCredit("OVERDUE", d("100"), d("0"), d("100"), TODAY.minusDays(5), TODAY));
    }

    @Test void overCreditingAPaidInvoiceKeepsItPaid() {
        // total 100, paid 100, credited 40: nothing owed, 40 is credit on account
        assertEquals("PAID", CreditRules.statusAfterCredit("PAID", d("100"), d("100"), d("40"), TODAY.minusDays(30), TODAY));
    }

    @Test void nothingLeftAfterPaymentsAndCreditIsPaid() {
        assertEquals("PAID", CreditRules.statusAfterCredit("PARTIAL", d("100"), d("60"), d("40"), TODAY.plusDays(5), TODAY));
    }

    @Test void stillOwingKeepsOrMovesTheStatusSensibly() {
        assertEquals("SENT", CreditRules.statusAfterCredit("SENT", d("100"), d("0"), d("30"), TODAY.plusDays(5), TODAY));
        assertEquals("OVERDUE", CreditRules.statusAfterCredit("OVERDUE", d("100"), d("0"), d("30"), TODAY.minusDays(1), TODAY));
        assertEquals("PARTIAL", CreditRules.statusAfterCredit("PARTIAL", d("100"), d("20"), d("30"), TODAY.plusDays(1), TODAY));
        assertEquals("OVERDUE", CreditRules.statusAfterCredit("PARTIAL", d("100"), d("20"), d("30"), TODAY.minusDays(1), TODAY));
    }
}

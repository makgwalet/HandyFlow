package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.TaxInvoiceRules.Line;
import za.co.handyflow.platform.accountant.application.internal.TaxInvoiceRules.Party;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TaxInvoiceRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private static final Party SUPPLIER = new Party("Dlamini & Co", "1 Main Rd, Sandton", "4123456789");
    private static final Party CLIENT = new Party("Acme (Pty) Ltd", "2 Side St, Pretoria", "4987654321");
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static Line line(String amount) { return new Line("Monthly bookkeeping", d("1"), d(amount), d("15"), d(amount)); }

    @Test void vatNumbersAreTenDigitsStartingWithFour() {
        assertTrue(TaxInvoiceRules.vatNumberValid("4123456789"));
        assertTrue(TaxInvoiceRules.vatNumberValid(" 4123456789 "));
        assertFalse(TaxInvoiceRules.vatNumberValid("3123456789"));
        assertFalse(TaxInvoiceRules.vatNumberValid("412345678"));
        assertFalse(TaxInvoiceRules.vatNumberValid("41234567890"));
        assertFalse(TaxInvoiceRules.vatNumberValid("41234X6789"));
        assertFalse(TaxInvoiceRules.vatNumberValid(null));
    }

    @Test void theGateStaysClosedUntilEverythingIsConfirmed() {
        assertEquals(4, TaxInvoiceRules.gateProblems(false, false, null, false).size());
        assertEquals(1, TaxInvoiceRules.gateProblems(true, false, "4123456789", true).size());   // only "not switched on"
        assertTrue(TaxInvoiceRules.gateProblems(true, true, "4123456789", true).isEmpty());
        assertFalse(TaxInvoiceRules.gateProblems(true, true, "4123456789", false).isEmpty());   // no approved rules
        assertFalse(TaxInvoiceRules.gateProblems(true, true, "bad", true).isEmpty());
    }

    @Test void aCompleteInvoiceHasNoProblems() {
        assertTrue(TaxInvoiceRules.invoiceProblems(SUPPLIER, CLIENT, TODAY, TODAY, List.of(line("1000.00")), d("1000.00"), d("150.00"), d("1150.00")).isEmpty());
    }

    @Test void aClientWithoutAVatNumberStillGetsAnInvoice() {
        Party noVat = new Party("Mrs Naidoo", "3 Hill Rd, Durban", null);
        assertTrue(TaxInvoiceRules.invoiceProblems(SUPPLIER, noVat, TODAY, TODAY, List.of(line("200.00")), d("200.00"), d("30.00"), d("230.00")).isEmpty());
    }

    @Test void missingDetailsAreEachReported() {
        List<String> p = TaxInvoiceRules.invoiceProblems(new Party("", "", "123"), new Party(" ", null, "12"), TODAY.plusDays(1), TODAY,
                List.of(line("100.00")), d("100.00"), d("15.00"), d("115.00"));
        assertEquals(7, p.size(), p.toString());
    }

    @Test void linesMustAddUpToTheFeeNote() {
        assertFalse(TaxInvoiceRules.invoiceProblems(SUPPLIER, CLIENT, TODAY, TODAY, List.of(line("900.00")), d("1000.00"), d("135.00"), d("1135.00")).isEmpty());
        assertFalse(TaxInvoiceRules.invoiceProblems(SUPPLIER, CLIENT, TODAY, TODAY, List.of(line("1000.00")), d("1000.00"), d("100.00"), d("1100.00")).isEmpty());
        assertFalse(TaxInvoiceRules.invoiceProblems(SUPPLIER, CLIENT, TODAY, TODAY, List.of(line("1000.00")), d("1000.00"), d("150.00"), d("1200.00")).isEmpty());
    }

    @Test void aFeeNoteWithNoLinesCannotBeInvoiced() {
        assertFalse(TaxInvoiceRules.invoiceProblems(SUPPLIER, CLIENT, TODAY, TODAY, List.of(), d("0"), d("0"), d("0")).isEmpty());
    }

    @Test void aOneCentRoundingDifferenceOnTheVatIsAccepted() {
        assertTrue(TaxInvoiceRules.invoiceProblems(SUPPLIER, CLIENT, TODAY, TODAY, List.of(line("33.33")), d("33.33"), d("5.01"), d("38.34")).isEmpty());
    }

    @Test void aCreditNoteNeedsAReasonAndCannotExceedWhatIsLeft() {
        assertTrue(TaxInvoiceRules.creditProblems(d("1000"), d("150"), d("0"), d("0"), d("200.00"), d("30.00"), "Overbilled hours").isEmpty());
        assertFalse(TaxInvoiceRules.creditProblems(d("1000"), d("150"), d("0"), d("0"), d("200.00"), d("30.00"), " ").isEmpty());
        assertFalse(TaxInvoiceRules.creditProblems(d("1000"), d("150"), d("0"), d("0"), d("0"), d("0"), "x").isEmpty());
        assertFalse(TaxInvoiceRules.creditProblems(d("1000"), d("150"), d("0"), d("0"), d("1000.01"), d("150"), "x").isEmpty());
        assertFalse(TaxInvoiceRules.creditProblems(d("1000"), d("150"), d("0"), d("0"), d("100"), d("150.01"), "x").isEmpty());
    }

    @Test void earlierCreditNotesUseUpTheInvoice() {
        assertTrue(TaxInvoiceRules.creditProblems(d("1000"), d("150"), d("800"), d("120"), d("200"), d("30"), "x").isEmpty());
        assertFalse(TaxInvoiceRules.creditProblems(d("1000"), d("150"), d("800"), d("120"), d("200.01"), d("30"), "x").isEmpty());
    }

    @Test void amountsWithMoreThanTwoDecimalsAreRefused() {
        assertFalse(TaxInvoiceRules.creditProblems(d("1000"), d("150"), d("0"), d("0"), d("10.005"), d("1.50"), "x").isEmpty());
    }

    @Test void numbersAreSequentialAndSeparateByType() {
        assertEquals("TI-000001", TaxInvoiceRules.number("TAX_INVOICE", 1));
        assertEquals("TI-001234", TaxInvoiceRules.number("TAX_INVOICE", 1234));
        assertEquals("CN-000007", TaxInvoiceRules.number("CREDIT_NOTE", 7));
    }
}

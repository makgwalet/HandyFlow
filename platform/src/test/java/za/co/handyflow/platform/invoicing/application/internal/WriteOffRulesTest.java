package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WriteOffRulesTest {
    private static BigDecimal n(String s) { return new BigDecimal(s); }
    private static final String WHY = "Customer has closed down and cannot be traced";

    @Test void outstandingTakesPaymentsCreditsAndWriteOffsOff() {
        assertEquals(n("30.00"), WriteOffRules.outstanding(n("100"), n("50"), n("10"), n("10")));
        assertEquals(n("0.00"), WriteOffRules.outstanding(n("100"), n("100"), n("0"), n("20")));
        assertEquals(n("100.00"), WriteOffRules.outstanding(n("100"), null, null, null));
    }

    @Test void aRequestNeedsAnIssuedInvoiceAnAmountWithinWhatIsOwedAndAReason() {
        assertNull(WriteOffRules.requestProblem("OVERDUE", n("100"), n("100"), WHY, false));
        assertNull(WriteOffRules.requestProblem("PARTIALLY_PAID", n("100"), n("40"), WHY, false));
        assertNotNull(WriteOffRules.requestProblem("DRAFT", n("100"), n("10"), WHY, false));
        assertNotNull(WriteOffRules.requestProblem("CANCELLED", n("100"), n("10"), WHY, false));
        assertTrue(WriteOffRules.requestProblem("OVERDUE", n("100"), n("100.01"), WHY, false).contains("still outstanding"));
        assertNotNull(WriteOffRules.requestProblem("OVERDUE", n("100"), n("0"), WHY, false));
        assertNotNull(WriteOffRules.requestProblem("OVERDUE", n("0"), n("5"), WHY, false));
        assertTrue(WriteOffRules.requestProblem("OVERDUE", n("100"), n("10"), "gone", false).contains("irrecoverable"));
        assertTrue(WriteOffRules.requestProblem("OVERDUE", n("100"), n("10"), WHY, true).contains("already waiting"));
    }

    @Test void theRequesterCannotApprove() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertNull(WriteOffRules.approveProblem(WriteOffRules.REQUESTED, a, b));
        assertTrue(WriteOffRules.approveProblem(WriteOffRules.REQUESTED, a, a).contains("cannot approve"));
        assertNotNull(WriteOffRules.approveProblem(WriteOffRules.APPROVED, a, b));
        assertNotNull(WriteOffRules.rejectProblem(WriteOffRules.REQUESTED, " "));
        assertNull(WriteOffRules.rejectProblem(WriteOffRules.REQUESTED, "Customer has agreed a plan"));
    }

    @Test void theVatInAWriteOffIsTheVatShareOfWhatIsLeft() {
        // invoice 1150 incl 150 VAT, nothing credited: writing off 575 carries 75
        assertEquals(n("75.00"), WriteOffRules.vatPart(n("575"), n("1150"), n("150")));
        // after a 115 credit note (15 VAT): 1035 left with 135 VAT; write off all 1035 -> 135
        assertEquals(n("135.00"), WriteOffRules.vatPart(n("1035"), n("1035"), n("135")));
        assertEquals(n("0.00"), WriteOffRules.vatPart(n("100"), n("1000"), n("0")));
    }

    @Test void reliefNeedsAnInvoiceBasisVendorThatChargedVatAndWasNotSold() {
        LocalDate issued = LocalDate.parse("2026-01-10"), off = LocalDate.parse("2026-11-01");
        assertTrue(WriteOffRules.relief(true, false, true, false, issued, off, 5).claim());
        assertTrue(WriteOffRules.relief(false, false, true, false, issued, off, 5).reason().contains("not VAT registered"));
        assertTrue(WriteOffRules.relief(true, false, false, false, issued, off, 5).reason().contains("no VAT"));
        assertTrue(WriteOffRules.relief(true, true, true, false, issued, off, 5).reason().contains("Payments-basis"));
        assertTrue(WriteOffRules.relief(true, false, true, true, issued, off, 5).reason().contains("factored"));
    }

    @Test void reliefHasATimeLimit() {
        LocalDate issued = LocalDate.parse("2020-01-10");
        assertTrue(WriteOffRules.relief(true, false, true, false, issued, LocalDate.parse("2025-01-10"), 5).claim());
        assertFalse(WriteOffRules.relief(true, false, true, false, issued, LocalDate.parse("2025-01-11"), 5).claim());
    }

    @Test void aWriteOffCanBeReversedOnlyWhileTheVatPeriodIsOpenAndNothingWasRecovered() {
        assertNull(WriteOffRules.reverseProblem(WriteOffRules.APPROVED, true, n("0")));
        assertTrue(WriteOffRules.reverseProblem(WriteOffRules.APPROVED, false, n("0")).contains("closed"));
        assertTrue(WriteOffRules.reverseProblem(WriteOffRules.APPROVED, true, n("10")).contains("recovered"));
        assertNotNull(WriteOffRules.reverseProblem(WriteOffRules.REQUESTED, true, n("0")));
    }

    @Test void aRecoveryIsLimitedToWhatWasWrittenOffAndSplitsOutTheVat() {
        assertNull(WriteOffRules.recoveryProblem(n("50"), n("100"), n("40")));
        assertTrue(WriteOffRules.recoveryProblem(n("61"), n("100"), n("40")).contains("60.00"));
        assertNotNull(WriteOffRules.recoveryProblem(n("1"), n("0"), n("0")));
        // 115 written off carrying 15 VAT; 57.50 recovered carries 7.50
        var r = WriteOffRules.recovery(n("57.50"), n("115"), n("15"), n("0"), n("0"));
        assertEquals(n("7.50"), r.vat());
        assertEquals(n("50.00"), r.income());
        // the last recovery takes the remaining VAT cents so the VAT brought back is exactly the VAT claimed
        var last = WriteOffRules.recovery(n("57.50"), n("115"), n("15"), n("57.50"), n("7.50"));
        assertEquals(n("7.50"), last.vat());
        var thirds = WriteOffRules.recovery(n("33.33"), n("100"), n("15"), n("66.67"), n("10.00"));
        assertEquals(n("5.00"), thirds.vat());
    }

    @Test void theInvoiceIsWrittenOffOnlyWhenNothingIsLeft() {
        assertEquals("WRITTEN_OFF", WriteOffRules.statusAfter("OVERDUE", n("0"), n("100")));
        assertEquals("OVERDUE", WriteOffRules.statusAfter("OVERDUE", n("40"), n("60")));
        assertEquals("PAID", WriteOffRules.statusAfter("PAID", n("0"), n("0")));
    }
}

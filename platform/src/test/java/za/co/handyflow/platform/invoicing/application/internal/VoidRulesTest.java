package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class VoidRulesTest {

    private static final BigDecimal Z = BigDecimal.ZERO;
    private static final BigDecimal TEN = BigDecimal.TEN;

    @Test void anIssuedOrOverdueOrDraftInvoiceWithNothingOnItCanBeVoided() {
        for (String s : new String[]{"DRAFT", "ISSUED", "OVERDUE"})
            assertNull(VoidRules.problem(s, Z, Z, Z, false, false), s);
    }

    @Test void nullAmountsCountAsNothing() {
        assertNull(VoidRules.problem("ISSUED", null, null, null, false, false));
    }

    @Test void paidPartlyPaidAndOverpaidInvoicesAreCreditedNotVoided() {
        for (String s : new String[]{"PAID", "PARTIALLY_PAID", "OVERPAID"})
            assertTrue(VoidRules.problem(s, Z, Z, Z, false, false).contains("credit note"), s);
    }

    @Test void aPaymentCreditNoteOrWriteOffBlocksTheVoid() {
        assertTrue(VoidRules.problem("ISSUED", TEN, Z, Z, false, false).contains("payment"));
        assertTrue(VoidRules.problem("OVERDUE", Z, TEN, Z, false, false).contains("credit note"));
        assertTrue(VoidRules.problem("ISSUED", Z, Z, TEN, false, false).contains("write-off"));
    }

    @Test void somethingWaitingForApprovalBlocksTheVoid() {
        assertTrue(VoidRules.problem("ISSUED", Z, Z, Z, true, false).contains("waiting for approval"));
        assertTrue(VoidRules.problem("ISSUED", Z, Z, Z, false, true).contains("waiting for approval"));
    }

    @Test void voidingTwiceOrAWrittenOffInvoiceIsRefused() {
        assertTrue(VoidRules.problem("CANCELLED", Z, Z, Z, false, false).contains("already"));
        assertTrue(VoidRules.problem("WRITTEN_OFF", Z, Z, Z, false, false).contains("write-off"));
    }

    @Test void aReasonIsRequiredAndCleaned() {
        assertEquals("Wrong customer", VoidRules.cleanReason("  Wrong \n customer "));
        assertThrows(IllegalArgumentException.class, () -> VoidRules.cleanReason(null));
        assertThrows(IllegalArgumentException.class, () -> VoidRules.cleanReason("ab"));
        assertThrows(IllegalArgumentException.class, () -> VoidRules.cleanReason("x".repeat(501)));
    }

    @Test void onlyAnIssuedInvoiceNeedsTheLedgerReversed() {
        assertFalse(VoidRules.needsLedgerReversal("DRAFT"));
        assertTrue(VoidRules.needsLedgerReversal("ISSUED"));
        assertTrue(VoidRules.needsLedgerReversal("OVERDUE"));
    }
}

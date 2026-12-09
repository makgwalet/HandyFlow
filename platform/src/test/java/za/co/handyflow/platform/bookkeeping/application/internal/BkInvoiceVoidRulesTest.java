package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkInvoiceVoidRules.problem;

class BkInvoiceVoidRulesTest {
    private static final String WHY = "Raised for the wrong client";
    private static final BigDecimal NONE = BigDecimal.ZERO;

    @Test void draftSentAndOverdueUnpaidInvoicesCanBeVoided() {
        assertNull(problem("DRAFT", NONE, WHY));
        assertNull(problem("SENT", NONE, WHY));
        assertNull(problem("OVERDUE", new BigDecimal("0.00"), WHY));
    }
    @Test void anInvoiceWithAnyPaymentCannot() {
        assertTrue(problem("PARTIAL", new BigDecimal("10.00"), WHY).contains("Payments have been recorded"));
        assertTrue(problem("PAID", new BigDecimal("500"), WHY).contains("Payments have been recorded"));
        assertTrue(problem("SENT", new BigDecimal("0.01"), WHY).contains("Payments have been recorded"));
        assertTrue(problem("PAID", null, WHY).contains("Payments have been recorded"));
    }
    @Test void onlyOnce() { assertTrue(problem("VOID", NONE, WHY).contains("already been voided")); }
    @Test void aReasonIsNeeded() {
        assertTrue(problem("SENT", NONE, "short").contains("Say why"));
        assertTrue(problem("SENT", NONE, null).contains("Say why"));
        assertTrue(problem("SENT", NONE, "            ").contains("Say why"));
    }
    @Test void voidedIsReportedBeforeReason() { assertTrue(problem("VOID", NONE, null).contains("already been voided")); }
}

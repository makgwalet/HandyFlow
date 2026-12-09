package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyTrustRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyTrustRules.Row;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyTrustRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void blankReferenceNeverCountsAsDuplicate() {
        assertNull(CollAgencyTrustRules.duplicateReferenceProblem(null, true));
        assertNull(CollAgencyTrustRules.duplicateReferenceProblem("  ", true));
    }

    @Test
    void usedReferenceIsRefused() {
        assertNotNull(CollAgencyTrustRules.duplicateReferenceProblem("EFT-1", true));
        assertNull(CollAgencyTrustRules.duplicateReferenceProblem("EFT-1", false));
    }

    @Test
    void reversalNeedsReceiptReasonAndHeldMoney() {
        assertNull(CollAgencyTrustRules.reversalProblem("RECEIPT", false, d("500"), d("200"), "Entered twice"));
        assertNotNull(CollAgencyTrustRules.reversalProblem("REMITTANCE", false, d("500"), d("200"), "x"));
        assertNotNull(CollAgencyTrustRules.reversalProblem("RECEIPT", false, d("500"), d("200"), " "));
        assertNotNull(CollAgencyTrustRules.reversalProblem("RECEIPT", true, d("500"), d("200"), "x"));
        assertNotNull(CollAgencyTrustRules.reversalProblem("RECEIPT", false, d("100"), d("200"), "x"));
        assertNull(CollAgencyTrustRules.reversalProblem("RECEIPT", false, d("200"), d("200"), "x"));
    }

    @Test
    void reconciliationAddsRowsUp() {
        var r = CollAgencyTrustRules.reconcile(List.of(new Row("RECEIPT", d("1000")), new Row("RECEIPT", d("300")),
                new Row("REVERSAL", d("300")), new Row("REMITTANCE", d("400"))), d("600"));
        assertEquals(0, r.expectedBalance().compareTo(d("600")));
        assertTrue(r.balanced());
        var off = CollAgencyTrustRules.reconcile(List.of(new Row("RECEIPT", d("1000"))), d("900"));
        assertFalse(off.balanced());
        assertEquals(0, off.difference().compareTo(d("-100")));
    }

    @Test
    void reconciliationTakesRefundsOffTheExpectedBalance() {
        var r = CollAgencyTrustRules.reconcile(List.of(new Row("RECEIPT", d("1000")), new Row("REFUND", d("80"))), d("920"));
        assertEquals(0, r.refunds().compareTo(d("80")));
        assertEquals(0, r.expectedBalance().compareTo(d("920")));
        assertTrue(r.balanced());
    }
}

package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookkeeping.application.internal.BkReconcileRules.Check;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BkReconcileRulesTest {
    private static final UUID BANK = UUID.randomUUID(), OTHER = UUID.randomUUID();
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static Check in(UUID lineAcct, String debit, String credit, boolean posted, boolean linked) {
        return new Check("CREDIT", d("500.00"), BANK, lineAcct, d(debit), d(credit), posted, linked);
    }

    @Test void moneyInMatchesDebitOfSameAmount() {
        assertNull(BkReconcileRules.problem(in(BANK, "500", "0", true, false)));
    }
    @Test void moneyOutMatchesCreditOfSameAmount() {
        assertNull(BkReconcileRules.problem(new Check("DEBIT", d("75.50"), BANK, BANK, d("0"), d("75.5"), true, false)));
    }
    @Test void draftEntryIsRefused() {
        assertNotNull(BkReconcileRules.problem(in(BANK, "500", "0", false, false)));
    }
    @Test void alreadyMatchedLineIsRefused() {
        assertTrue(BkReconcileRules.problem(in(BANK, "500", "0", true, true)).contains("already matched"));
    }
    @Test void lineOnAnotherAccountIsRefused() {
        assertTrue(BkReconcileRules.problem(in(OTHER, "500", "0", true, false)).contains("not on this bank account"));
    }
    @Test void wrongSideIsRefused() {
        assertTrue(BkReconcileRules.problem(in(BANK, "0", "500", true, false)).contains("debit"));
    }
    @Test void differentAmountIsRefused() {
        assertTrue(BkReconcileRules.problem(in(BANK, "499.99", "0", true, false)).contains("differ"));
    }
    @Test void untiedBankAccountIsRefused() {
        assertNotNull(BkReconcileRules.problem(new Check("CREDIT", d("1"), null, BANK, d("1"), d("0"), true, false)));
    }
}

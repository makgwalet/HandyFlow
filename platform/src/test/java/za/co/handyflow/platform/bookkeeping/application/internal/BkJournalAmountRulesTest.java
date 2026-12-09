package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class BkJournalAmountRulesTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }

    @Test void plainPositiveAmountsPass() {
        assertNull(BkJournalEditRules.amountProblem(b("100"), null));
        assertNull(BkJournalEditRules.amountProblem(null, b("0.01")));
        assertNull(BkJournalEditRules.amountProblem(b("12.50"), b("0")));
        assertNull(BkJournalEditRules.amountProblem(b("12.500"), null)); // trailing zeros are not extra decimals
    }
    @Test void aNegativeAmountIsRefused() {
        assertTrue(BkJournalEditRules.amountProblem(b("-5"), null).contains("negative"));
        assertTrue(BkJournalEditRules.amountProblem(null, b("-0.01")).contains("negative"));
    }
    @Test void moreThanTwoDecimalsIsRefused() {
        assertTrue(BkJournalEditRules.amountProblem(b("1.005"), null).contains("two decimals"));
        assertTrue(BkJournalEditRules.amountProblem(null, b("0.001")).contains("two decimals"));
    }
}

package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class BankAccountRulesTest {

    @Test void validDetailsPass() {
        assertNull(BankAccountRules.editProblem("FNB", "Main cheque", "6201 2345-678", "250655", "CURRENT"));
        assertNull(BankAccountRules.editProblem("FNB", "Main", "123", null, null));
        assertNull(BankAccountRules.editProblem("FNB", "Main", "123", "  ", "SAVINGS"));
    }

    @Test void namesAndNumberAreRequired() {
        assertNotNull(BankAccountRules.editProblem(" ", "Main", "123", null, null));
        assertNotNull(BankAccountRules.editProblem("FNB", "", "123", null, null));
        assertNotNull(BankAccountRules.editProblem("FNB", "Main", null, null, null));
    }

    @Test void oddCharactersAndLengthsAreRefused() {
        assertNotNull(BankAccountRules.editProblem("FNB", "Main", "12;DROP", null, null));
        assertNotNull(BankAccountRules.editProblem("FNB", "Main", "1".repeat(31), null, null));
        assertNotNull(BankAccountRules.editProblem("FNB", "Main", "123", "a/b", null));
        assertNotNull(BankAccountRules.editProblem("x".repeat(101), "Main", "123", null, null));
        assertNotNull(BankAccountRules.editProblem("FNB", "x".repeat(101), "123", null, null));
    }

    @Test void theTypeMustBeOneWeKnow() {
        assertNotNull(BankAccountRules.editProblem("FNB", "Main", "123", null, "GOLD"));
        assertNull(BankAccountRules.editProblem("FNB", "Main", "123", null, "CREDIT"));
    }

    @Test void closingNeedsAllLinesReconciledAndNothingLeftInTheAccount() {
        assertNull(BankAccountRules.closeProblem(true, 0, BigDecimal.ZERO));
        assertNull(BankAccountRules.closeProblem(true, 0, new BigDecimal("0.00")));
        assertNull(BankAccountRules.closeProblem(true, 0, null));
        assertTrue(BankAccountRules.closeProblem(true, 1, BigDecimal.ZERO).contains("1 statement line is not reconciled"));
        assertTrue(BankAccountRules.closeProblem(true, 3, BigDecimal.ZERO).contains("3 statement lines are not reconciled"));
        assertTrue(BankAccountRules.closeProblem(true, 0, new BigDecimal("12.50")).contains("12.50"));
        assertNotNull(BankAccountRules.closeProblem(true, 0, new BigDecimal("-0.01")));
    }

    @Test void aClosedAccountCannotBeClosedAgainOrAnOpenOneReopened() {
        assertNotNull(BankAccountRules.closeProblem(false, 0, BigDecimal.ZERO));
        assertNull(BankAccountRules.reopenProblem(false));
        assertNotNull(BankAccountRules.reopenProblem(true));
    }

    @Test void closeAlsoNeedsAnEmptyLedgerAccount() {
        assertNull(BankAccountRules.closeProblem(true, 0, BigDecimal.ZERO, BigDecimal.ZERO));
        assertNull(BankAccountRules.closeProblem(true, 0, null, null));
        assertNull(BankAccountRules.closeProblem(true, 0, BigDecimal.ZERO, new BigDecimal("0.00")));
        assertTrue(BankAccountRules.closeProblem(true, 0, BigDecimal.ZERO, new BigDecimal("150.00")).contains("150.00"));
        assertNotNull(BankAccountRules.closeProblem(true, 0, BigDecimal.ZERO, new BigDecimal("-5.00")));
        // the earlier problems still come first
        assertTrue(BankAccountRules.closeProblem(true, 2, BigDecimal.ZERO, new BigDecimal("9")).contains("not reconciled"));
    }
}

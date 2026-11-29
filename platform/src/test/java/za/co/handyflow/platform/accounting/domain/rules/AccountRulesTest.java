package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class AccountRulesTest {

    private static AccountRules.Current custom(boolean lines, String opening) {
        return new AccountRules.Current(false, "5100", "EXPENSE", lines, new BigDecimal(opening));
    }
    private static final AccountRules.Current SYSTEM = new AccountRules.Current(true, "4000", "INCOME", true, BigDecimal.ZERO);

    @Test void codesAreShortAndHaveNoSpaces() {
        assertNull(AccountRules.codeProblem("5100"));
        assertNull(AccountRules.codeProblem(" 5100.1-A_b "));
        assertNotNull(AccountRules.codeProblem(""));
        assertNotNull(AccountRules.codeProblem(null));
        assertNotNull(AccountRules.codeProblem("51 00"));
        assertNotNull(AccountRules.codeProblem("x".repeat(21)));
        assertNull(AccountRules.codeProblem("x".repeat(20)));
        assertEquals("5100", AccountRules.normaliseCode(" 5100 "));
    }

    @Test void namesAreNeededAndBounded() {
        assertNull(AccountRules.nameProblem("Rent"));
        assertNotNull(AccountRules.nameProblem("  "));
        assertNotNull(AccountRules.nameProblem("x".repeat(201)));
        assertNull(AccountRules.nameProblem("x".repeat(200)));
    }

    @Test void aCustomAccountWithoutFiguresCanChangeAnything() {
        assertNull(AccountRules.editProblem(custom(false, "0"), "5200", "Rent", "ASSET", false));
    }

    @Test void aStandardAccountCanOnlyBeRenamed() {
        assertNull(AccountRules.editProblem(SYSTEM, "4000", "Sales", "INCOME", false));
        assertNotNull(AccountRules.editProblem(SYSTEM, "4001", "Sales", "INCOME", false));
        assertNotNull(AccountRules.editProblem(SYSTEM, "4000", "Sales", "EXPENSE", false));
    }

    @Test void theTypeCannotChangeOnceThereAreJournalsOrAnOpeningBalance() {
        assertNotNull(AccountRules.editProblem(custom(true, "0"), "5100", "Rent", "ASSET", false));
        assertNotNull(AccountRules.editProblem(custom(false, "100.00"), "5100", "Rent", "ASSET", false));
        assertNull(AccountRules.editProblem(custom(true, "100.00"), "5100", "Rent and rates", "EXPENSE", false), "same type is fine");
        assertNull(AccountRules.editProblem(custom(true, "0"), "5101", "Rent", "EXPENSE", false), "the code can change on a custom account");
    }

    @Test void aCodeAnotherAccountUsesIsRefusedButKeepingYourOwnIsNot() {
        assertNotNull(AccountRules.editProblem(custom(false, "0"), "5200", "Rent", "EXPENSE", true));
        assertNull(AccountRules.editProblem(custom(false, "0"), "5100", "Rent", "EXPENSE", true));
    }

    @Test void anUnknownTypeOrBlankFieldIsRefused() {
        assertNotNull(AccountRules.editProblem(custom(false, "0"), "5100", "Rent", "BOGUS", false));
        assertNotNull(AccountRules.editProblem(custom(false, "0"), "5100", "Rent", null, false));
        assertNotNull(AccountRules.editProblem(custom(false, "0"), "", "Rent", "EXPENSE", false));
        assertNotNull(AccountRules.editProblem(custom(false, "0"), "5100", " ", "EXPENSE", false));
    }

    @Test void anAccountCanBeSwitchedOffOnlyWhenNothingIsOnIt() {
        assertNull(AccountRules.deactivateProblem(false, true, BigDecimal.ZERO, 0, false));
        assertNull(AccountRules.deactivateProblem(false, true, new BigDecimal("0.00"), 0, false));
        assertNotNull(AccountRules.deactivateProblem(false, true, new BigDecimal("0.01"), 0, false));
        assertNotNull(AccountRules.deactivateProblem(false, true, new BigDecimal("-5"), 0, false));
        assertNotNull(AccountRules.deactivateProblem(false, true, BigDecimal.ZERO, 2, false));
        assertTrue(AccountRules.deactivateProblem(false, true, BigDecimal.ZERO, 2, false).contains("2 draft journal lines"));
        assertTrue(AccountRules.deactivateProblem(false, true, BigDecimal.ZERO, 1, false).contains("1 draft journal line."));
        assertNotNull(AccountRules.deactivateProblem(false, true, BigDecimal.ZERO, 0, true));
        assertNotNull(AccountRules.deactivateProblem(true, true, BigDecimal.ZERO, 0, false));
        assertNotNull(AccountRules.deactivateProblem(false, false, BigDecimal.ZERO, 0, false));
    }

    @Test void switchingOnIsRefusedOnlyWhenAlreadyOn() {
        assertNull(AccountRules.activateProblem(false));
        assertNotNull(AccountRules.activateProblem(true));
    }
}

package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.accounting.domain.rules.BankOpeningRules.problem;

class BankOpeningRulesTest {

    @Test void anAmountBeforeAnyStatementLineIsAccepted() {
        assertNull(problem(new BigDecimal("12500.50"), false, null));
        assertNull(problem(BigDecimal.ZERO, false, null));
    }

    @Test void anOverdrawnAccountIsAllowed() { assertNull(problem(new BigDecimal("-300"), false, null)); }

    @Test void noAmountIsRefused() { assertNotNull(problem(null, false, null)); }

    @Test void moreThanTwoDecimalsIsRefused() {
        assertTrue(problem(new BigDecimal("1.001"), false, null).contains("two decimal"));
        assertNull(problem(new BigDecimal("1.100"), false, null));
    }

    @Test void onceStatementLinesExistItCannotChange() {
        assertTrue(problem(BigDecimal.TEN, true, null).contains("Statement lines"));
    }

    @Test void onceSignedOffItCannotChange() {
        assertTrue(problem(BigDecimal.TEN, false, LocalDate.of(2026, 3, 31)).contains("signed off through 2026-03-31"));
    }
}

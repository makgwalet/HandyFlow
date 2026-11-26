package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class CorrectionRulesTest {
    private final UUID raiser = UUID.randomUUID(), reviewer = UUID.randomUUID(), other = UUID.randomUUID();
    private BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void raiseChecks() {
        assertNull(CorrectionRules.raiseProblem("RECOVERY", d("1500.00"), 3, "Paid twice in November"));
        assertNotNull(CorrectionRules.raiseProblem("OTHER", d("1500"), 1, "Paid twice in November"));
        assertNotNull(CorrectionRules.raiseProblem("ARREARS", d("0"), 1, "Paid twice in November"));
        assertNotNull(CorrectionRules.raiseProblem("ARREARS", d("10.005"), 1, "Paid twice in November"));
        assertNotNull(CorrectionRules.raiseProblem("ARREARS", d("2000000"), 1, "Paid twice in November"));
        assertNotNull(CorrectionRules.raiseProblem("ARREARS", d("100"), 0, "Paid twice in November"));
        assertNotNull(CorrectionRules.raiseProblem("ARREARS", d("100"), 13, "Paid twice in November"));
        assertNotNull(CorrectionRules.raiseProblem("ARREARS", d("100"), 1, "  no "));
    }
    @Test void planSumsToTheTotal() {
        List<BigDecimal> p = CorrectionRules.plan(d("100.00"), 3);
        assertEquals(List.of(d("33.34"), d("33.33"), d("33.33")), p);
        assertEquals(0, p.stream().reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(d("100.00")));
        assertEquals(List.of(d("500.00")), CorrectionRules.plan(d("500.00"), 1));
        assertEquals(0, CorrectionRules.plan(d("0.05"), 12).stream().reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(d("0.05")));
    }
    @Test void arrearsNeverWarn() { assertTrue(CorrectionRules.warnings("ARREARS", d("9999"), d("10"), false).isEmpty()); }
    @Test void recoveryWarnsWithoutWrittenAgreement() { assertEquals(1, CorrectionRules.warnings("RECOVERY", d("100"), d("10000"), false).size()); }
    @Test void recoveryWarnsAboveAQuarter() {
        assertEquals(1, CorrectionRules.warnings("RECOVERY", d("2501"), d("10000"), true).size());
        assertTrue(CorrectionRules.warnings("RECOVERY", d("2500"), d("10000"), true).isEmpty());
    }
    @Test void recoveryWarnsWhenPayIsUnknown() { assertEquals(1, CorrectionRules.warnings("RECOVERY", d("100"), null, true).size()); }

    @Test void theRaiserMayNotDecide() { assertNotNull(CorrectionRules.decideProblem("RAISED", raiser, raiser, null, true)); }
    @Test void theReviewerMayDecide() { assertNull(CorrectionRules.decideProblem("RAISED", raiser, reviewer, reviewer, false)); }
    @Test void someoneElseMayNotWhenAReviewerIsAssigned() { assertNotNull(CorrectionRules.decideProblem("RAISED", raiser, other, reviewer, false)); }
    @Test void anAdministratorMayDecide() { assertNull(CorrectionRules.decideProblem("RAISED", raiser, other, reviewer, true)); }
    @Test void aDecidedCorrectionCannotBeDecidedAgain() { assertNotNull(CorrectionRules.decideProblem("APPROVED", raiser, reviewer, reviewer, false)); }
    @Test void rejectionAndCancellationNeedAReason() {
        assertNotNull(CorrectionRules.rejectProblem(" "));
        assertNull(CorrectionRules.rejectProblem("Amount is wrong"));
        assertNull(CorrectionRules.cancelProblem("APPROVED", "Employee left"));
        assertNotNull(CorrectionRules.cancelProblem("COMPLETED", "Employee left"));
        assertNotNull(CorrectionRules.cancelProblem("RAISED", ""));
    }
    @Test void applyChecks() {
        assertNull(CorrectionRules.applyProblem("APPROVED", "PLANNED", false, "DRAFT", true, false, false));
        assertNotNull(CorrectionRules.applyProblem("RAISED", "PLANNED", false, "DRAFT", true, false, false));
        assertNotNull(CorrectionRules.applyProblem("APPROVED", "APPLIED", false, "DRAFT", true, false, false));
        assertNotNull(CorrectionRules.applyProblem("APPROVED", "PLANNED", true, "DRAFT", true, false, false));
        assertNotNull(CorrectionRules.applyProblem("APPROVED", "PLANNED", false, "CALCULATED", true, false, false));
        assertNotNull(CorrectionRules.applyProblem("APPROVED", "PLANNED", false, "DRAFT", false, false, false));
        assertNotNull(CorrectionRules.applyProblem("APPROVED", "PLANNED", false, "DRAFT", true, true, false));
        assertNotNull(CorrectionRules.applyProblem("APPROVED", "PLANNED", false, "DRAFT", true, false, true));
    }
    @Test void unapplyOnlyWhileTheRunCanStillChange() {
        assertNull(CorrectionRules.unapplyProblem("APPLIED", "DRAFT"));
        assertNull(CorrectionRules.unapplyProblem("APPLIED", "REVERSED"));
        assertNotNull(CorrectionRules.unapplyProblem("APPLIED", "FINALISED"));
        assertNotNull(CorrectionRules.unapplyProblem("PLANNED", "DRAFT"));
    }
    @Test void componentCodes() {
        assertEquals("OTHER_TAXABLE", CorrectionRules.componentCode("ARREARS"));
        assertEquals("OTHER_DEDUCTION", CorrectionRules.componentCode("RECOVERY"));
    }
}

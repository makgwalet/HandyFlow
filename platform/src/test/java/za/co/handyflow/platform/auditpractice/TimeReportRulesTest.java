package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.TimeReportRules;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class TimeReportRulesTest {
    @Test
    void aPeriodHasBothEndsInOrderAndIsNotHuge() {
        assertNull(TimeReportRules.periodProblem(null, null));
        assertNull(TimeReportRules.periodProblem(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
        assertNull(TimeReportRules.periodProblem(LocalDate.of(2026, 5, 5), LocalDate.of(2026, 5, 5)));
        assertNotNull(TimeReportRules.periodProblem(LocalDate.of(2026, 1, 1), null));
        assertNotNull(TimeReportRules.periodProblem(null, LocalDate.of(2026, 1, 1)));
        assertNotNull(TimeReportRules.periodProblem(LocalDate.of(2026, 6, 1), LocalDate.of(2026, 5, 1)));
        assertNotNull(TimeReportRules.periodProblem(LocalDate.of(2020, 1, 1), LocalDate.of(2026, 1, 1)));
    }

    @Test
    void overBudgetNeedsABudgetAndMoreHoursThanIt() {
        assertTrue(TimeReportRules.overBudget(new BigDecimal("101"), new BigDecimal("100")));
        assertFalse(TimeReportRules.overBudget(new BigDecimal("100"), new BigDecimal("100")));
        assertFalse(TimeReportRules.overBudget(new BigDecimal("500"), null));
        assertFalse(TimeReportRules.overBudget(new BigDecimal("500"), BigDecimal.ZERO));
    }
}

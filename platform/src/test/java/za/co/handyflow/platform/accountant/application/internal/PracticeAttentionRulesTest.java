package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.dto.PracticeServiceDtos.WorkloadRow;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PracticeAttentionRulesTest {

    private static WorkloadRow row(int next30, int overdue, String hours, int runs) {
        return new WorkloadRow(UUID.randomUUID(), "Thandi", 10, 5, 2, next30, overdue,
                new BigDecimal(hours), BigDecimal.ZERO, BigDecimal.ZERO, runs);
    }

    @Test void normalLoadHasNoReasons() {
        assertTrue(PracticeAttentionRules.overloadReasons(row(10, 1, "120", 3)).isEmpty());
    }

    @Test void threeOverdueIsOverloaded() {
        assertEquals(1, PracticeAttentionRules.overloadReasons(row(0, 3, "10", 0)).size());
    }

    @Test void deadlinesPlusRunsAreAddedTogether() {
        assertEquals(1, PracticeAttentionRules.overloadReasons(row(20, 0, "10", 5)).size());
        assertTrue(PracticeAttentionRules.overloadReasons(row(20, 0, "10", 4)).isEmpty());
    }

    @Test void longHoursAreFlaggedAndSeveralReasonsAreListed() {
        assertEquals(3, PracticeAttentionRules.overloadReasons(row(30, 4, "200", 0)).size());
        assertEquals(1, PracticeAttentionRules.overloadReasons(row(0, 0, "190", 0)).size());
    }

    @Test void overdueDeadlineIsAlwaysCritical() {
        assertEquals("CRITICAL", PracticeAttentionRules.deadlineRisk(-1, false, false));
        assertEquals("CRITICAL", PracticeAttentionRules.deadlineRisk(-30, true, true));
    }

    @Test void upcomingDeadlineIsHighWhenClientIsBehind() {
        assertEquals("HIGH", PracticeAttentionRules.deadlineRisk(5, true, false));
        assertEquals("HIGH", PracticeAttentionRules.deadlineRisk(0, false, true));
        assertEquals("WATCH", PracticeAttentionRules.deadlineRisk(14, false, false));
    }

    @Test void deadlineOutsideWindowIsNotShown() {
        assertNull(PracticeAttentionRules.deadlineRisk(15, true, true));
    }

    @Test void lateRate() {
        assertNull(PracticeAttentionRules.lateRatePercent(0, 0));
        assertEquals(new BigDecimal("50"), PracticeAttentionRules.lateRatePercent(2, 4));
        assertEquals(new BigDecimal("33"), PracticeAttentionRules.lateRatePercent(1, 3));
    }

    @Test void lowRealisationNeedsBothLowPercentAndWorthwhileValue() {
        assertTrue(PracticeAttentionRules.lowRealisation(new BigDecimal("69.9"), new BigDecimal("5000")));
        assertFalse(PracticeAttentionRules.lowRealisation(new BigDecimal("70"), new BigDecimal("5000")));
        assertFalse(PracticeAttentionRules.lowRealisation(new BigDecimal("10"), new BigDecimal("999")));
        assertFalse(PracticeAttentionRules.lowRealisation(null, new BigDecimal("5000")));
    }
}

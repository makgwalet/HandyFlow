package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.RollForwardRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class RollForwardRulesTest {

    @Test void onlyFinishedEngagementsRollOnceEach() {
        assertNull(RollForwardRules.rollProblem("COMPLETED", false));
        assertNull(RollForwardRules.rollProblem("ARCHIVED", false));
        assertNotNull(RollForwardRules.rollProblem("FIELDWORK", false));
        assertNotNull(RollForwardRules.rollProblem("DECLINED", false));
        assertNotNull(RollForwardRules.rollProblem("COMPLETED", true));
    }

    @Test void periodsMoveOneYearAndKeepMonthEnds() {
        assertEquals(LocalDate.of(2026, 3, 1), RollForwardRules.nextYear(LocalDate.of(2025, 3, 1)));
        assertEquals(LocalDate.of(2027, 2, 28), RollForwardRules.nextYear(LocalDate.of(2026, 2, 28)));
        assertEquals(LocalDate.of(2028, 2, 29), RollForwardRules.nextYear(LocalDate.of(2027, 2, 28)));   // month end stays month end
        assertEquals(LocalDate.of(2029, 2, 28), RollForwardRules.nextYear(LocalDate.of(2028, 2, 29)));
        assertEquals(LocalDate.of(2026, 12, 31), RollForwardRules.nextYear(LocalDate.of(2025, 12, 31)));
        assertEquals(LocalDate.of(2026, 6, 15), RollForwardRules.nextYear(LocalDate.of(2025, 6, 15)));
    }

    @Test void theNewPeriodStartsAfterTheOldOneEnded() {
        LocalDate oldEnd = LocalDate.of(2026, 2, 28);
        assertNull(RollForwardRules.newPeriodProblem(oldEnd, LocalDate.of(2026, 3, 1), LocalDate.of(2027, 2, 28)));
        assertNotNull(RollForwardRules.newPeriodProblem(oldEnd, LocalDate.of(2026, 2, 28), LocalDate.of(2027, 2, 28)));
        assertNotNull(RollForwardRules.newPeriodProblem(oldEnd, LocalDate.of(2027, 3, 1), LocalDate.of(2026, 3, 1)));
    }
}

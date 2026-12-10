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

    @Test void onlyUnresolvedPointsCarryForward() {
        assertTrue(RollForwardRules.carriesForward("OPEN"));
        assertTrue(RollForwardRules.carriesForward("RESPONDED"));
        assertFalse(RollForwardRules.carriesForward("RESOLVED"));
        assertFalse(RollForwardRules.carriesForward(null));
    }

    @Test void carriedTextNamesItsSourceAndStaysWithinTheLimits() {
        assertEquals("Carried forward from COM-0003 point 2: Bank rec late", RollForwardRules.carriedMatter("COM-0003", 2, "Bank rec late"));
        assertEquals(5000, RollForwardRules.carriedMatter("COM-0003", 2, "x".repeat(5000)).length());
        assertEquals("Open points carried forward from COM-0003 (FY26 letter)", RollForwardRules.carriedTitle("COM-0003", " FY26 letter "));
        assertEquals("Open points carried forward from COM-0003", RollForwardRules.carriedTitle("COM-0003", " "));
        assertEquals(200, RollForwardRules.carriedTitle("COM-0003", "t".repeat(500)).length());
    }
}

package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.StrategyRules;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StrategyRulesTest {
    private static final UUID ID = UUID.randomUUID();

    @Test
    void detailsAreChecked() {
        assertNull(StrategyRules.detailsProblem("Three year strategy", 2026, 2028));
        assertNull(StrategyRules.detailsProblem("Five years", 2026, 2030));
        assertNotNull(StrategyRules.detailsProblem("ab", 2026, 2028));
        assertNotNull(StrategyRules.detailsProblem(null, 2026, 2028));
        assertNotNull(StrategyRules.detailsProblem("Backwards", 2028, 2026));
        assertNotNull(StrategyRules.detailsProblem("Six years", 2026, 2031));
        assertNotNull(StrategyRules.detailsProblem("Too early", 1999, 2001));
    }

    @Test
    void anApprovedStrategyIsFrozen() {
        assertNull(StrategyRules.editProblem("DRAFT"));
        assertNotNull(StrategyRules.editProblem("APPROVED"));
        assertNotNull(StrategyRules.coverageProblem("APPROVED", 2027, 2026, 2028, null));
    }

    @Test
    void coverageMustFallInsideTheStrategy() {
        assertNull(StrategyRules.coverageProblem("DRAFT", 2026, 2026, 2028, "why"));
        assertNull(StrategyRules.coverageProblem("DRAFT", 2028, 2026, 2028, null));
        assertNotNull(StrategyRules.coverageProblem("DRAFT", 2025, 2026, 2028, null));
        assertNotNull(StrategyRules.coverageProblem("DRAFT", 2029, 2026, 2028, null));
        assertNotNull(StrategyRules.coverageProblem("DRAFT", 2027, 2026, 2028, "x".repeat(301)));
    }

    @Test
    void approvalNeedsCoverageAndADraft() {
        assertNull(StrategyRules.approveProblem("DRAFT", 1));
        assertNotNull(StrategyRules.approveProblem("DRAFT", 0));
        assertNotNull(StrategyRules.approveProblem("APPROVED", 3));
    }

    @Test
    void aHighRiskAreaInNoYearIsFlagged() {
        var a = StrategyRules.analyse(ID, "Payroll", "HIGH", List.of(), List.of(), 2026, 2028, 2026);
        assertEquals(List.of("NOT_IN_STRATEGY"), a.flags());
        assertEquals(List.of("NOT_IN_STRATEGY"), StrategyRules.analyse(ID, "x", "CRITICAL", List.of(), List.of(), 2026, 2028, 2026).flags());
        assertTrue(StrategyRules.analyse(ID, "x", "LOW", List.of(), List.of(), 2026, 2028, 2026).flags().isEmpty());
        assertTrue(StrategyRules.analyse(ID, "x", null, List.of(), List.of(), 2026, 2028, 2026).flags().isEmpty());
    }

    @Test
    void aPassedYearWithNoPlanEntryIsFlagged() {
        var a = StrategyRules.analyse(ID, "Stock", "MEDIUM", List.of(2026, 2027), List.of(2027), 2026, 2028, 2028);
        assertEquals(List.of("MISSED_YEAR"), a.flags());
        assertTrue(StrategyRules.analyse(ID, "Stock", "MEDIUM", List.of(2026, 2027), List.of(2026, 2027), 2026, 2028, 2028).flags().isEmpty());
        assertTrue(StrategyRules.analyse(ID, "Stock", "MEDIUM", List.of(2027), List.of(), 2026, 2028, 2027).flags().isEmpty(), "the current year is not missed yet");
    }

    @Test
    void planYearsOutsideTheStrategyAreIgnoredAndYearsAreSorted() {
        var a = StrategyRules.analyse(ID, "x", "LOW", List.of(2028, 2026), List.of(2030, 2027, 2026), 2026, 2028, 2026);
        assertEquals(List.of(2026, 2028), a.strategyYears());
        assertEquals(List.of(2026, 2027), a.plannedYears());
    }

    @Test
    void summaryCountsFlags() {
        var s = StrategyRules.summarise(List.of(
                StrategyRules.analyse(ID, "a", "HIGH", List.of(), List.of(), 2026, 2028, 2026),
                StrategyRules.analyse(ID, "b", "LOW", List.of(2026), List.of(), 2026, 2028, 2027),
                StrategyRules.analyse(ID, "c", "LOW", List.of(2026), List.of(2026), 2026, 2028, 2027)));
        assertEquals(3, s.areas());
        assertEquals(1, s.highRiskNotInStrategy());
        assertEquals(1, s.missedYears());
    }
}

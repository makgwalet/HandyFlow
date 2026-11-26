package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.payrollbureau.domain.rules.RunReviewRules.Finding;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ExceptionRulesTest {
    private final UUID emp = UUID.randomUUID();
    private Finding warn(String code, UUID e) { return new Finding("WARN", code, e, "Thandi", "msg"); }

    @Test void newFindingsAreInserted() {
        var p = ExceptionRules.plan(Map.of(), List.of(warn("NO_EMAIL", emp)));
        assertEquals(1, p.insert().size()); assertTrue(p.clear().isEmpty());
    }
    @Test void aFindingNoLongerReportedIsCleared() {
        var p = ExceptionRules.plan(Map.of(ExceptionRules.key("NO_EMAIL", emp), "OPEN"), List.of());
        assertEquals(List.of(ExceptionRules.key("NO_EMAIL", emp)), p.clear());
    }
    @Test void anExplainedFindingThatIsFixedIsCleared() {
        var p = ExceptionRules.plan(Map.of(ExceptionRules.key("NO_EMAIL", emp), "EXPLAINED"), List.of());
        assertEquals(1, p.clear().size());
    }
    @Test void aClearedFindingNotReportedStaysCleared() {
        var p = ExceptionRules.plan(Map.of(ExceptionRules.key("NO_EMAIL", emp), "CLEARED"), List.of());
        assertTrue(p.clear().isEmpty());
    }
    @Test void aClearedFindingThatComesBackIsReopened() {
        String k = ExceptionRules.key("NO_EMAIL", emp);
        var p = ExceptionRules.plan(Map.of(k, "CLEARED"), List.of(warn("NO_EMAIL", emp)));
        assertEquals(List.of(k), p.reopen()); assertEquals(1, p.refresh().size()); assertTrue(p.insert().isEmpty());
    }
    @Test void anExplainedFindingStaysExplainedWhileStillReported() {
        var p = ExceptionRules.plan(Map.of(ExceptionRules.key("NO_EMAIL", emp), "EXPLAINED"), List.of(warn("NO_EMAIL", emp)));
        assertTrue(p.reopen().isEmpty()); assertTrue(p.clear().isEmpty()); assertEquals(1, p.refresh().size());
    }
    @Test void repeatedFindingsAreCountedOnce() {
        var p = ExceptionRules.plan(Map.of(), List.of(warn("NO_EMAIL", emp), warn("NO_EMAIL", emp)));
        assertEquals(1, p.insert().size());
    }
    @Test void runWideFindingsHaveTheirOwnKey() {
        assertFalse(ExceptionRules.key("NO_EMPLOYEES", null).equals(ExceptionRules.key("NO_EMPLOYEES", emp)));
        assertEquals(ExceptionRules.key("X", null), ExceptionRules.key("X", null));
    }
    @Test void stagesFollowTheRunStatus() {
        assertEquals("PREFLIGHT", ExceptionRules.currentStage("DRAFT"));
        assertEquals("VARIANCE", ExceptionRules.currentStage("CALCULATED"));
        assertEquals("VARIANCE", ExceptionRules.stageOf("NET_PAY_CHANGED"));
        assertEquals("PREFLIGHT", ExceptionRules.stageOf("NO_BANK_ACCOUNT"));
    }
    @Test void blockingProblemsCannotBeExplained() {
        assertNotNull(ExceptionRules.explainProblem("BLOCK", "OPEN", "It is fine really"));
    }
    @Test void aWarningNeedsAReason() {
        assertNotNull(ExceptionRules.explainProblem("WARN", "OPEN", null));
        assertNotNull(ExceptionRules.explainProblem("WARN", "OPEN", "ok"));
        assertNotNull(ExceptionRules.explainProblem("WARN", "OPEN", "   ok  "));
        assertNull(ExceptionRules.explainProblem("WARN", "OPEN", "Pays cash by agreement"));
    }
    @Test void aFixedExceptionCannotBeExplained() { assertNotNull(ExceptionRules.explainProblem("WARN", "CLEARED", "Pays cash by agreement")); }
    @Test void aTooLongReasonIsRefused() { assertNotNull(ExceptionRules.explainProblem("WARN", "OPEN", "x".repeat(1001))); }
    @Test void onlyAnExplanationCanBeWithdrawn() {
        assertNull(ExceptionRules.reopenProblem("EXPLAINED"));
        assertNotNull(ExceptionRules.reopenProblem("OPEN"));
    }
    @Test void blockingFirstThenOpenThenExplained() {
        LocalDate d = LocalDate.of(2026, 12, 1);
        assertTrue(ExceptionRules.compare("BLOCK", "OPEN", d.plusDays(9), "WARN", "OPEN", d) < 0);
        assertTrue(ExceptionRules.compare("WARN", "OPEN", d.plusDays(9), "WARN", "EXPLAINED", d) < 0);
        assertTrue(ExceptionRules.compare("WARN", "OPEN", d, "WARN", "OPEN", d.plusDays(1)) < 0);
    }
}

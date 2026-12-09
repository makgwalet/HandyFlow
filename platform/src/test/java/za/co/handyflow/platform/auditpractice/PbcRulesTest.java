package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.PbcRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PbcRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

    @Test
    void requestsAreChangedOnlyWhileTheEngagementIsRunning() {
        assertNull(PbcRules.openProblem("FIELDWORK"));
        assertNull(PbcRules.openProblem("ACCEPTED"));
        assertNotNull(PbcRules.openProblem("PROPOSAL"));
        assertNotNull(PbcRules.openProblem("COMPLETED"));
    }

    @Test
    void aRequestMovesOnlyAlongAllowedSteps() {
        assertNull(PbcRules.moveProblem("REQUESTED", "RECEIVED", null, 0));
        assertNotNull(PbcRules.moveProblem("REQUESTED", "ACCEPTED", null, 1));
        assertNotNull(PbcRules.moveProblem("ACCEPTED", "RECEIVED", null, 1));
        assertNotNull(PbcRules.moveProblem("REQUESTED", "NOPE", null, 0));
        assertNull(PbcRules.moveProblem("NOT_AVAILABLE", "REQUESTED", null, 0));
    }

    @Test
    void acceptingNeedsEvidence_returningNeedsTheReason() {
        assertNotNull(PbcRules.moveProblem("RECEIVED", "ACCEPTED", null, 0));
        assertNull(PbcRules.moveProblem("RECEIVED", "ACCEPTED", null, 2));
        assertNotNull(PbcRules.moveProblem("RECEIVED", "RETURNED", " ", 1));
        assertNull(PbcRules.moveProblem("RECEIVED", "RETURNED", "Wrong period", 1));
        assertNotNull(PbcRules.moveProblem("REQUESTED", "NOT_AVAILABLE", null, 0));
        assertNull(PbcRules.moveProblem("ACCEPTED", "RETURNED", "Reopened: page missing", 1));
    }

    @Test
    void overdueMeansPastDueAndStillWithTheClient() {
        assertTrue(PbcRules.overdue("REQUESTED", TODAY.minusDays(1), TODAY));
        assertTrue(PbcRules.overdue("RETURNED", TODAY.minusDays(1), TODAY));
        assertFalse(PbcRules.overdue("REQUESTED", TODAY, TODAY));
        assertFalse(PbcRules.overdue("RECEIVED", TODAY.minusDays(5), TODAY));
        assertFalse(PbcRules.overdue("REQUESTED", null, TODAY));
    }

    @Test
    void evidenceNeedsATitleSourceDateAndSomethingToFindIt() {
        assertNull(PbcRules.evidenceProblem("Bank statement", "CLIENT", "stmt.pdf", null, null, TODAY, TODAY));
        assertNull(PbcRules.evidenceProblem("Count sheet", "FIRM", null, null, "Attended count, sheets 1-4", TODAY, TODAY));
        assertNotNull(PbcRules.evidenceProblem("", "CLIENT", "a", null, null, TODAY, TODAY));
        assertNotNull(PbcRules.evidenceProblem("x", "OTHER", "a", null, null, TODAY, TODAY));
        assertNotNull(PbcRules.evidenceProblem("x", "CLIENT", null, " ", null, TODAY, TODAY));
        assertNotNull(PbcRules.evidenceProblem("x", "CLIENT", "a", null, null, null, TODAY));
        assertNotNull(PbcRules.evidenceProblem("x", "CLIENT", "a", null, null, TODAY.plusDays(1), TODAY));
    }

    @Test
    void evidenceBehindAnAcceptedRequestStays() {
        assertNotNull(PbcRules.evidenceRemoveProblem("ACCEPTED"));
        assertNull(PbcRules.evidenceRemoveProblem("RECEIVED"));
        assertNull(PbcRules.evidenceRemoveProblem(""));
    }
}

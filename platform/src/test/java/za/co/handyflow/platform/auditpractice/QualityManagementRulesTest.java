package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.QualityManagementRules;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class QualityManagementRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test
    void risksNeedAnAreaAndText() {
        assertNull(QualityManagementRules.riskProblem("RESOURCES", "Too few reviewers"));
        assertNotNull(QualityManagementRules.riskProblem("OTHER_AREA", "x"));
        assertNotNull(QualityManagementRules.riskProblem(null, "x"));
        assertNotNull(QualityManagementRules.riskProblem("RESOURCES", " "));
        assertNull(QualityManagementRules.activeProblem("ACTIVE"));
        assertNotNull(QualityManagementRules.activeProblem("RETIRED"));
    }

    @Test
    void retiringNeedsAReason() {
        assertNull(QualityManagementRules.retireProblem("ACTIVE", "No longer relevant"));
        assertNotNull(QualityManagementRules.retireProblem("ACTIVE", ""));
        assertNotNull(QualityManagementRules.retireProblem("RETIRED", "x"));
    }

    @Test
    void checksNeedAResultADateAndAnoteWhenIssuesAreNoted() {
        assertNull(QualityManagementRules.checkProblem("ACTIVE", "NO_ISSUES", null, TODAY, TODAY));
        assertNull(QualityManagementRules.checkProblem("ACTIVE", "ISSUES_NOTED", "Two late files", TODAY, TODAY));
        assertNotNull(QualityManagementRules.checkProblem("ACTIVE", "ISSUES_NOTED", " ", TODAY, TODAY));
        assertNotNull(QualityManagementRules.checkProblem("ACTIVE", "MAYBE", null, TODAY, TODAY));
        assertNotNull(QualityManagementRules.checkProblem("ACTIVE", "NO_ISSUES", null, TODAY.plusDays(1), TODAY));
        assertNotNull(QualityManagementRules.checkProblem("ACTIVE", "NO_ISSUES", null, null, TODAY));
        assertNotNull(QualityManagementRules.checkProblem("RETIRED", "NO_ISSUES", null, TODAY, TODAY));
    }

    @Test
    void deficienciesNeedAPlanAndASecondPersonToClose() {
        assertNull(QualityManagementRules.startProblem("OPEN", "Reminders"));
        assertNotNull(QualityManagementRules.startProblem("OPEN", " "));
        assertNotNull(QualityManagementRules.startProblem("CLOSED", "x"));
        assertNull(QualityManagementRules.closeProblem("REMEDIATING", A, B, "Confirmed on three files"));
        assertNotNull(QualityManagementRules.closeProblem("REMEDIATING", A, A, "x"));
        assertNotNull(QualityManagementRules.closeProblem("REMEDIATING", A, B, ""));
        assertNotNull(QualityManagementRules.closeProblem("OPEN", A, B, "x"));
    }
}

package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.ReportRules;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReportRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test
    void textIsRequiredAndOnlyDraftsChange() {
        assertNull(ReportRules.bodyProblem("Report"));
        assertNotNull(ReportRules.bodyProblem(" "));
        assertNull(ReportRules.editProblem("DRAFT"));
        assertNotNull(ReportRules.editProblem("APPROVED"));
        assertNotNull(ReportRules.editProblem("ISSUED"));
    }

    @Test
    void approvalNeedsAPartnerOtherThanTheDrafterAndADate() {
        assertNull(ReportRules.approveProblem("DRAFT", A, B, "PARTNER", TODAY));
        assertNotNull(ReportRules.approveProblem("DRAFT", A, A, "PARTNER", TODAY));
        assertNotNull(ReportRules.approveProblem("DRAFT", A, B, "MANAGER", TODAY));
        assertNotNull(ReportRules.approveProblem("DRAFT", A, B, null, TODAY));
        assertNotNull(ReportRules.approveProblem("DRAFT", A, B, "PARTNER", null));
        assertNotNull(ReportRules.approveProblem("APPROVED", A, B, "PARTNER", TODAY));
    }

    @Test
    void withdrawingNeedsAReason() {
        assertNull(ReportRules.withdrawProblem("APPROVED", "Late adjustment"));
        assertNotNull(ReportRules.withdrawProblem("APPROVED", " "));
        assertNotNull(ReportRules.withdrawProblem("DRAFT", "x"));
        assertNotNull(ReportRules.withdrawProblem("ISSUED", "x"));
    }

    @Test
    void issuingNeedsAnApprovedReportAndASensibleDate() {
        assertNull(ReportRules.issueProblem("APPROVED", "PARTNER", TODAY, TODAY.minusDays(2), TODAY));
        assertNotNull(ReportRules.issueProblem("DRAFT", "PARTNER", TODAY, null, TODAY));
        assertNotNull(ReportRules.issueProblem("APPROVED", null, TODAY, TODAY, TODAY));
        assertNotNull(ReportRules.issueProblem("APPROVED", "PARTNER", null, TODAY, TODAY));
        assertNotNull(ReportRules.issueProblem("APPROVED", "PARTNER", TODAY.plusDays(1), TODAY, TODAY));
        assertNotNull(ReportRules.issueProblem("APPROVED", "PARTNER", TODAY.minusDays(3), TODAY.minusDays(2), TODAY));
    }
}

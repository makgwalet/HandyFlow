package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.TaxRuleRules.Set_;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TaxRuleRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    private static Set_ set(int v, String status, String from) { return new Set_(UUID.randomUUID(), v, status, LocalDate.parse(from)); }

    @Test void proposalNeedsKeyDateSummaryAndContent() {
        assertNull(TaxRuleRules.proposeProblem("DEADLINES", TODAY, "Annual update", "{}"));
        assertNotNull(TaxRuleRules.proposeProblem("PAYE", TODAY, "x", "{}"));
        assertNotNull(TaxRuleRules.proposeProblem(null, TODAY, "x", "{}"));
        assertNotNull(TaxRuleRules.proposeProblem("DEADLINES", null, "x", "{}"));
        assertNotNull(TaxRuleRules.proposeProblem("DEADLINES", TODAY, " ", "{}"));
        assertNotNull(TaxRuleRules.proposeProblem("DEADLINES", TODAY, "x", ""));
        assertNotNull(TaxRuleRules.proposeProblem("DEADLINES", TODAY, "x".repeat(301), "{}"));
    }

    @Test void approvalNeedsEverythingAndASecondPerson() {
        assertNull(TaxRuleRules.approvalProblem("SUBMITTED", "T. Dlamini", "SAIT 123", TODAY, "Tax Admin Act s 12", A, B, TODAY));
        assertNotNull(TaxRuleRules.approvalProblem("DRAFT", "T", "R", TODAY, "ref", A, B, TODAY));
        assertNotNull(TaxRuleRules.approvalProblem("SUBMITTED", " ", "R", TODAY, "ref", A, B, TODAY));
        assertNotNull(TaxRuleRules.approvalProblem("SUBMITTED", "T", null, TODAY, "ref", A, B, TODAY));
        assertNotNull(TaxRuleRules.approvalProblem("SUBMITTED", "T", "R", null, "ref", A, B, TODAY));
        assertNotNull(TaxRuleRules.approvalProblem("SUBMITTED", "T", "R", TODAY.plusDays(1), "ref", A, B, TODAY));
        assertNotNull(TaxRuleRules.approvalProblem("SUBMITTED", "T", "R", TODAY, "", A, B, TODAY));
        assertNotNull(TaxRuleRules.approvalProblem("SUBMITTED", "T", "R", TODAY, "ref", A, null, TODAY));
    }

    @Test void theProposerCannotApprove() {
        assertNotNull(TaxRuleRules.approvalProblem("SUBMITTED", "T", "R", TODAY, "ref", A, A, TODAY));
    }

    @Test void noApprovedSetMeansPending() {
        assertEquals(TaxRuleRules.PENDING, TaxRuleRules.state(List.of(), TODAY));
        assertEquals(TaxRuleRules.PENDING, TaxRuleRules.state(List.of(set(1, "SUBMITTED", "2026-01-01"), set(2, "REJECTED", "2026-01-01")), TODAY));
    }

    @Test void anApprovedSetThatHasNotStartedYetIsStillPending() {
        assertEquals(TaxRuleRules.PENDING, TaxRuleRules.state(List.of(set(1, "APPROVED", "2027-03-01")), TODAY));
    }

    @Test void theLatestEffectiveApprovedVersionIsInForceAndOldOnesAreKept() {
        Set_ v1 = set(1, "APPROVED", "2025-03-01"), v2 = set(2, "APPROVED", "2026-03-01"), v3 = set(3, "APPROVED", "2027-03-01");
        assertEquals(v2, TaxRuleRules.activeOn(List.of(v1, v2, v3), TODAY));
        assertEquals(v1, TaxRuleRules.activeOn(List.of(v1, v2, v3), LocalDate.of(2025, 12, 1)));
        assertEquals(TaxRuleRules.APPROVED, TaxRuleRules.state(List.of(v1, v2, v3), TODAY));
    }

    @Test void sameEffectiveDateTakesTheHigherVersion() {
        Set_ v1 = set(1, "APPROVED", "2026-03-01"), v2 = set(2, "APPROVED", "2026-03-01");
        assertEquals(v2, TaxRuleRules.activeOn(List.of(v1, v2), TODAY));
    }

    @Test void retiredAndRejectedSetsNeverApply() {
        assertNull(TaxRuleRules.activeOn(List.of(set(1, "RETIRED", "2026-01-01"), set(2, "REJECTED", "2026-01-01")), TODAY));
    }
}

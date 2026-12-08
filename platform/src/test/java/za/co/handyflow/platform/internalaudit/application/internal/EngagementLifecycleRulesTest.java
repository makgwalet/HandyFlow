package za.co.handyflow.platform.internalaudit.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.EngagementLifecycleRules.Member;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class EngagementLifecycleRulesTest {
    static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();
    static final Member LEAD = new Member(A, "Ann", "AUDIT_MANAGER"), JUNIOR = new Member(B, "Ben", "AUDITOR");

    @Test
    void readyNeedsObjectivesScopeLeadAndEveryDeclaration() {
        assertTrue(EngagementLifecycleRules.readiness("obj", "scope", List.of(LEAD, JUNIOR), Map.of(A, false, B, false)).isEmpty());
        assertEquals(1, EngagementLifecycleRules.readiness(" ", "scope", List.of(LEAD), Map.of(A, false)).size());
        assertEquals(1, EngagementLifecycleRules.readiness("obj", null, List.of(LEAD), Map.of(A, false)).size());
        var noLead = EngagementLifecycleRules.readiness("obj", "scope", List.of(JUNIOR), Map.of(B, false));
        assertEquals(1, noLead.size());
        assertTrue(noLead.get(0).contains("Head of Internal Audit or an Audit Manager"));
        var missing = EngagementLifecycleRules.readiness("obj", "scope", List.of(LEAD, JUNIOR), Map.of(A, false));
        assertEquals(List.of("Ben has not declared whether they have a conflict of interest."), missing);
    }

    @Test
    void nothingFilledInGivesEveryProblem() {
        assertEquals(3, EngagementLifecycleRules.readiness(null, null, List.of(), Map.of()).size());
    }

    @Test
    void headOfAuditCountsAsALead() {
        assertTrue(EngagementLifecycleRules.readiness("o", "s", List.of(new Member(A, "Ann", "HEAD_OF_INTERNAL_AUDIT")), Map.of(A, false)).isEmpty());
    }

    @Test
    void conflictedListsOnlyLatestConflicts() {
        assertEquals(List.of(JUNIOR), EngagementLifecycleRules.conflicted(List.of(LEAD, JUNIOR), Map.of(A, false, B, true)));
        assertTrue(EngagementLifecycleRules.conflicted(List.of(LEAD), Map.of()).isEmpty());
    }

    @Test
    void aConflictNeedsADescription() {
        assertNull(EngagementLifecycleRules.declarationProblem(false, null));
        assertNotNull(EngagementLifecycleRules.declarationProblem(true, "short"));
        assertNull(EngagementLifecycleRules.declarationProblem(true, "I audited this area last year as a consultant"));
        assertNotNull(EngagementLifecycleRules.declarationProblem(true, "x".repeat(501)));
    }

    @Test
    void onlyPlanningCanBeRequestedAndOnlyWhenReady() {
        assertNull(EngagementLifecycleRules.requestProblem("PLANNING", List.of()));
        assertTrue(EngagementLifecycleRules.requestProblem("FIELDWORK", List.of()).contains("fieldwork"));
        assertTrue(EngagementLifecycleRules.requestProblem("PLANNING", List.of("Write the engagement's scope.")).startsWith("Not ready to start"));
    }

    @Test
    void conflictsNeedARecordedReasonToApprove() {
        assertNull(EngagementLifecycleRules.conflictProblem(0, null));
        assertTrue(EngagementLifecycleRules.conflictProblem(1, null).contains("1 team member has"));
        assertTrue(EngagementLifecycleRules.conflictProblem(2, "ok").contains("2 team members have"));
        assertNull(EngagementLifecycleRules.conflictProblem(2, "Ben will not review the payroll workpapers"));
    }

    @Test
    void requesterApprovesOnlyWithAReason() {
        assertTrue(EngagementLifecycleRules.approval(A, B, null).allowed());
        assertFalse(EngagementLifecycleRules.approval(A, A, null).allowed());
        var w = EngagementLifecycleRules.approval(A, A, "One-person audit team, no one else can approve");
        assertTrue(w.allowed() && w.waived());
    }

    @Test
    void movesFollowTheLifecycle() {
        assertNull(EngagementLifecycleRules.moveProblem("FIELDWORK", "REPORTING", false, null));
        assertNull(EngagementLifecycleRules.moveProblem("REPORTING", "CLOSED", true, null));
        assertNotNull(EngagementLifecycleRules.moveProblem("REPORTING", "CLOSED", false, null));
        assertNull(EngagementLifecycleRules.moveProblem("REPORTING", "CLOSED", false, "Cancelled by the audit committee on 3 December"));
        assertNotNull(EngagementLifecycleRules.moveProblem("REPORTING", "FIELDWORK", true, null));
        assertNull(EngagementLifecycleRules.moveProblem("REPORTING", "FIELDWORK", true, "New evidence came to light"));
    }

    @Test
    void thereIsNoShortcutAroundApproval() {
        assertNotNull(EngagementLifecycleRules.moveProblem("PLANNING", "FIELDWORK", true, "A long enough reason here"));
        assertNotNull(EngagementLifecycleRules.moveProblem("PLANNING", "CLOSED", true, "A long enough reason here"));
        assertNotNull(EngagementLifecycleRules.moveProblem("CLOSED", "FIELDWORK", true, "A long enough reason here"));
        assertNotNull(EngagementLifecycleRules.moveProblem("FIELDWORK", "CLOSED", true, "A long enough reason here"));
        assertNotNull(EngagementLifecycleRules.moveProblem("FIELDWORK", null, true, null));
    }
}

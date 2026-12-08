package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.ApprovalSeparationRules;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ApprovalSeparationRulesTest {
    static final UUID CREATOR = UUID.randomUUID(), OTHER = UUID.randomUUID();
    static final String REASON = "Only one person in the audit team";

    @Test
    void someoneElseMayApproveThePlan() {
        var d = ApprovalSeparationRules.planApproval(CREATOR, OTHER, null);
        assertTrue(d.allowed());
        assertFalse(d.waived());
    }

    @Test
    void aPlanWithNoRecordedCreatorCanBeApproved() {
        assertTrue(ApprovalSeparationRules.planApproval(null, OTHER, null).allowed());
    }

    @Test
    void theCreatorCannotApproveWithoutAReason() {
        var d = ApprovalSeparationRules.planApproval(CREATOR, CREATOR, null);
        assertFalse(d.allowed());
        assertTrue(d.message().contains("someone else"));
        assertFalse(ApprovalSeparationRules.planApproval(CREATOR, CREATOR, "   ").allowed());
    }

    @Test
    void theCreatorMayApproveWithARecordedReason() {
        var d = ApprovalSeparationRules.planApproval(CREATOR, CREATOR, REASON);
        assertTrue(d.allowed());
        assertTrue(d.waived());
    }

    @Test
    void theReasonMustBeTheRightLength() {
        assertFalse(ApprovalSeparationRules.planApproval(CREATOR, CREATOR, "too short").allowed());
        assertFalse(ApprovalSeparationRules.planApproval(CREATOR, CREATOR, "x".repeat(301)).allowed());
        assertTrue(ApprovalSeparationRules.planApproval(CREATOR, CREATOR, "x".repeat(10)).allowed());
    }

    @Test
    void anAreaOutsideAnyApprovedPlanCanBeOverriddenDirectly() {
        assertTrue(ApprovalSeparationRules.overrideAfterApproval(false).allowed());
    }

    @Test
    void anAreaInAnApprovedPlanCannotBeOverriddenDirectlyByAnyone() {
        var no = ApprovalSeparationRules.overrideAfterApproval(true);
        assertFalse(no.allowed());
        assertTrue(no.message().contains("approved annual plan"));
        assertTrue(no.message().contains("Ask for the change"));
        assertEquals("SECOND_PERSON_REQUIRED", ApprovalSeparationRules.OVERRIDE_CODE);
    }
}

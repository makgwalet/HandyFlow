package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.PlanChangeRequestRules;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PlanChangeRequestRulesTest {
    static final String REASON = "Audit of payroll moved because of the system migration";
    static final UUID ASKER = UUID.randomUUID(), OTHER = UUID.randomUUID();

    static String change(String plan, Integer q, String status, String rationale, String reason) {
        return PlanChangeRequestRules.requestProblem(plan, "CHANGE_ENTRY", q, status, rationale, reason, 2, "PLANNED", "Risk based");
    }

    @Test
    void onlyADraftIsChangedDirectly() {
        assertNull(PlanChangeRequestRules.directChangeProblem("DRAFT"));
        assertNotNull(PlanChangeRequestRules.directChangeProblem("APPROVED"));
        assertNotNull(PlanChangeRequestRules.directChangeProblem("ACTIVE"));
    }

    @Test
    void aRequestOnAnApprovedPlanWithAReasonIsAccepted() {
        assertNull(change("APPROVED", 3, null, null, REASON));
        assertNull(change("ACTIVE", null, "DEFERRED", null, REASON));
        assertNull(PlanChangeRequestRules.requestProblem("APPROVED", "ADD_ENTRY", 1, null, "New regulation", REASON, null, null, null));
    }

    @Test
    void aClosedPlanAndADraftPlanTakeNoRequest() {
        assertTrue(change("CLOSED", 3, null, null, REASON).contains("closed"));
        assertTrue(change("DRAFT", 3, null, null, REASON).contains("draft"));
    }

    @Test
    void theReasonIsTenToThreeHundredCharacters() {
        assertNotNull(change("APPROVED", 3, null, null, null));
        assertNotNull(change("APPROVED", 3, null, null, "too short"));
        assertNotNull(change("APPROVED", 3, null, null, "x".repeat(301)));
    }

    @Test
    void valuesAreChecked() {
        assertNotNull(change("APPROVED", 5, null, null, REASON));
        assertNotNull(change("APPROVED", 3, "DONE", null, REASON));
        assertNotNull(PlanChangeRequestRules.requestProblem("APPROVED", "REMOVE_ENTRY", 1, null, null, REASON, null, null, null));
    }

    @Test
    void aChangeMustDifferFromTheEntryAsItIs() {
        assertTrue(change("APPROVED", 2, null, null, REASON).contains("Nothing is different"));
        assertTrue(change("APPROVED", 2, "PLANNED", "Risk based", REASON).contains("Nothing is different"));
        assertNull(change("APPROVED", 2, null, "Board request", REASON));
    }

    @Test
    void theAskerNeedsARecordedReasonToApproveTheirOwnRequest() {
        assertTrue(PlanChangeRequestRules.approval(ASKER, OTHER, null).allowed());
        var refused = PlanChangeRequestRules.approval(ASKER, ASKER, null);
        assertFalse(refused.allowed());
        assertEquals("SEGREGATION_OF_DUTIES", refused.code());
        var waived = PlanChangeRequestRules.approval(ASKER, ASKER, "Only one audit administrator in this team");
        assertTrue(waived.allowed() && waived.waived());
    }

    @Test
    void rejectingNeedsANote() {
        assertNotNull(PlanChangeRequestRules.rejectProblem(null));
        assertNull(PlanChangeRequestRules.rejectProblem("Quarter 3 is already full"));
    }
}

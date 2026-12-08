package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.OverrideRequestRules;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class OverrideRequestRulesTest {
    static final UUID ASKER = UUID.randomUUID(), OTHER = UUID.randomUUID();
    static final String REASON = "Payroll system was migrated in the second quarter";

    @Test
    void aValidRequestHasNoProblem() {
        assertNull(OverrideRequestRules.requestProblem("MEDIUM", "HIGH", REASON));
    }

    @Test
    void theLevelMustBeOneOfTheFourAndMustDiffer() {
        assertNotNull(OverrideRequestRules.requestProblem("MEDIUM", null, REASON));
        assertNotNull(OverrideRequestRules.requestProblem("MEDIUM", "SEVERE", REASON));
        assertTrue(OverrideRequestRules.requestProblem("MEDIUM", "MEDIUM", REASON).contains("already rated MEDIUM"));
    }

    @Test
    void theReasonIsTenToFiveHundredCharacters() {
        assertNotNull(OverrideRequestRules.requestProblem("LOW", "HIGH", null));
        assertNotNull(OverrideRequestRules.requestProblem("LOW", "HIGH", "too short"));
        assertNotNull(OverrideRequestRules.requestProblem("LOW", "HIGH", "x".repeat(501)));
        assertNull(OverrideRequestRules.requestProblem("LOW", "HIGH", "  " + "x".repeat(10) + "  "));
        assertNull(OverrideRequestRules.requestProblem("LOW", "HIGH", "x".repeat(500)));
    }

    @Test
    void aDifferentPersonMayApproveWithoutANote() {
        var d = OverrideRequestRules.approval(ASKER, OTHER, null);
        assertTrue(d.allowed());
        assertFalse(d.waived());
    }

    @Test
    void theAskerCannotApproveTheirOwnRequestWithoutAReason() {
        var d = OverrideRequestRules.approval(ASKER, ASKER, null);
        assertFalse(d.allowed());
        assertEquals("SEGREGATION_OF_DUTIES", d.code());
        assertFalse(OverrideRequestRules.approval(ASKER, ASKER, "short").allowed());
        assertFalse(OverrideRequestRules.approval(ASKER, ASKER, "x".repeat(501)).allowed());
    }

    @Test
    void aOnePersonTeamCanApproveWithARecordedReason() {
        var d = OverrideRequestRules.approval(ASKER, ASKER, "Only one person in the audit team");
        assertTrue(d.allowed());
        assertTrue(d.waived());
    }

    @Test
    void rejectingNeedsANote() {
        assertNotNull(OverrideRequestRules.rejectProblem(null));
        assertNotNull(OverrideRequestRules.rejectProblem("no"));
        assertNull(OverrideRequestRules.rejectProblem("The evidence does not support it"));
    }
}

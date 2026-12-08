package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.CommitteeMinutesRules;

import static org.junit.jupiter.api.Assertions.*;

class CommitteeMinutesRulesTest {
    private static final String TEXT = "The committee noted the stores audit and asked for a follow-up in March.";

    @Test
    void minutesAreForAHeldMeeting() {
        assertNotNull(CommitteeMinutesRules.saveProblem("PLANNED", null, TEXT));
        assertNotNull(CommitteeMinutesRules.saveProblem("CANCELLED", null, TEXT));
        assertNull(CommitteeMinutesRules.saveProblem("HELD", null, TEXT));
        assertNull(CommitteeMinutesRules.saveProblem("HELD", "DRAFT", TEXT));
    }

    @Test
    void approvedMinutesCannotBeChanged() {
        assertTrue(CommitteeMinutesRules.saveProblem("HELD", "APPROVED", TEXT).contains("no longer be changed"));
    }

    @Test
    void minutesNeedRealText() {
        assertNotNull(CommitteeMinutesRules.saveProblem("HELD", null, null));
        assertNotNull(CommitteeMinutesRules.saveProblem("HELD", null, "too short"));
        assertNotNull(CommitteeMinutesRules.saveProblem("HELD", null, "x".repeat(20001)));
        assertNull(CommitteeMinutesRules.saveProblem("HELD", null, "x".repeat(20000)));
    }

    @Test
    void approvalNeedsDraftMinutes() {
        assertNotNull(CommitteeMinutesRules.approveProblem(null));
        assertNotNull(CommitteeMinutesRules.approveProblem("APPROVED"));
        assertNull(CommitteeMinutesRules.approveProblem("DRAFT"));
    }
}

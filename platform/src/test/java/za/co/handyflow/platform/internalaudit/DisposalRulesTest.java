package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.DisposalRules;

import static org.junit.jupiter.api.Assertions.*;

class DisposalRulesTest {
    private static final String WHY = "Retention period has ended";

    @Test
    void onlyAClosedEngagementPastRetentionCanBePutForward() {
        assertNull(DisposalRules.requestProblem("PAST_RETENTION", false, false, WHY));
        for (String s : new String[]{"WITHIN_RETENTION", "NOT_CLOSED", "NO_DATE"}) assertTrue(DisposalRules.requestProblem(s, false, false, WHY) != null, s);
    }

    @Test
    void heldRecordsCannotBePutForward() {
        assertTrue(DisposalRules.requestProblem("HELD", false, false, WHY).contains("legal hold"));
    }

    @Test
    void aReasonIsNeededAndDuplicatesAreRefused() {
        assertNotNull(DisposalRules.requestProblem("PAST_RETENTION", false, false, "short"));
        assertNotNull(DisposalRules.requestProblem("PAST_RETENTION", false, false, null));
        assertNotNull(DisposalRules.requestProblem("PAST_RETENTION", true, false, WHY));
        assertNotNull(DisposalRules.requestProblem("PAST_RETENTION", false, true, WHY));
    }

    @Test
    void aDecisionIsMadeOnce() {
        assertNull(DisposalRules.decideProblem("REQUESTED", true, false, null, false));
        assertNotNull(DisposalRules.decideProblem("APPROVED", true, false, null, false));
        assertNotNull(DisposalRules.decideProblem("REJECTED", false, false, WHY, false));
    }

    @Test
    void approvalIsRefusedWhileHeld() {
        assertTrue(DisposalRules.decideProblem("REQUESTED", true, false, WHY, true).contains("legal hold"));
    }

    @Test
    void ownRequestNeedsAReasonToApprove() {
        assertNotNull(DisposalRules.decideProblem("REQUESTED", true, true, null, false));
        assertNotNull(DisposalRules.decideProblem("REQUESTED", true, true, "ok", false));
        assertNull(DisposalRules.decideProblem("REQUESTED", true, true, WHY, false));
    }

    @Test
    void rejectionNeedsAReason() {
        assertNotNull(DisposalRules.decideProblem("REQUESTED", false, false, null, false));
        assertNull(DisposalRules.decideProblem("REQUESTED", false, false, WHY, false));
    }

    @Test
    void onlyTheRequesterWithdrawsAnOpenRequest() {
        assertNull(DisposalRules.withdrawProblem("REQUESTED", true));
        assertNotNull(DisposalRules.withdrawProblem("REQUESTED", false));
        assertNotNull(DisposalRules.withdrawProblem("APPROVED", true));
    }
}

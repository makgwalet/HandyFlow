package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyDisputeRules;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyDisputeRulesTest {
    @Test
    void aLiveAccountCanBeDisputedOnceWithAReason() {
        assertNull(CollAgencyDisputeRules.raiseProblem("IN_PROGRESS", false, "DEBTOR", "I never bought this"));
        assertNull(CollAgencyDisputeRules.raiseProblem("PAYMENT_PLAN_ACTIVE", false, "CLIENT", "Wrong customer"));
        assertNotNull(CollAgencyDisputeRules.raiseProblem("IN_PROGRESS", true, "DEBTOR", "x"));
    }

    @Test
    void aFinishedAccountCannotBeDisputed() {
        for (String s : new String[]{"RECOVERED", "RETURNED_TO_CLIENT", "WRITTEN_OFF", "CLOSED"}) {
            assertNotNull(CollAgencyDisputeRules.raiseProblem(s, false, "DEBTOR", "x"));
        }
    }

    @Test
    void whoRaisedItAndWhyAreRequired() {
        assertNotNull(CollAgencyDisputeRules.raiseProblem("IN_PROGRESS", false, null, "x"));
        assertNotNull(CollAgencyDisputeRules.raiseProblem("IN_PROGRESS", false, "NEIGHBOUR", "x"));
        assertNotNull(CollAgencyDisputeRules.raiseProblem("IN_PROGRESS", false, "DEBTOR", "  "));
    }

    @Test
    void resolvingNeedsAnOpenDisputeAnOutcomeAndANote() {
        assertNull(CollAgencyDisputeRules.resolveProblem(true, "DEBT_STANDS", "Proof of purchase supplied"));
        assertNull(CollAgencyDisputeRules.resolveProblem(true, "RETURNED_TO_CLIENT", "Client withdrew"));
        assertNotNull(CollAgencyDisputeRules.resolveProblem(false, "DEBT_STANDS", "x"));
        assertNotNull(CollAgencyDisputeRules.resolveProblem(true, "WAIVED", "x"));
        assertNotNull(CollAgencyDisputeRules.resolveProblem(true, null, "x"));
        assertNotNull(CollAgencyDisputeRules.resolveProblem(true, "DEBT_STANDS", ""));
    }

    @Test
    void theAccountGoesBackToWhereItWas() {
        assertEquals("PAYMENT_PLAN_ACTIVE", CollAgencyDisputeRules.statusAfterDebtStands("PAYMENT_PLAN_ACTIVE"));
        assertEquals("IN_PROGRESS", CollAgencyDisputeRules.statusAfterDebtStands("IN_PROGRESS"));
        assertEquals("IN_PROGRESS", CollAgencyDisputeRules.statusAfterDebtStands("PLACED"));
        assertEquals("IN_PROGRESS", CollAgencyDisputeRules.statusAfterDebtStands("DISPUTED"));
        assertEquals("IN_PROGRESS", CollAgencyDisputeRules.statusAfterDebtStands(null));
    }

    @Test
    void theHoldOnlyBitesWhenSwitchedOn() {
        assertNull(CollAgencyDisputeRules.planProblem(false, true));
        assertNull(CollAgencyDisputeRules.planProblem(true, false));
        assertNotNull(CollAgencyDisputeRules.planProblem(true, true));
    }
}

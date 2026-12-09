package za.co.handyflow.platform.debtcollection.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.debtcollection.domain.model.CaseStatus;

import java.util.EnumSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CaseTransitionRulesTest {

    @Test
    void workingStatusesMoveBetweenThemselves() {
        assertEquals(EnumSet.of(CaseStatus.DEMAND_SENT, CaseStatus.PAYMENT_PLAN_ACTIVE), CaseTransitionRules.allowedTargets(CaseStatus.OPEN, false));
        assertNull(CaseTransitionRules.problem(CaseStatus.DEMAND_SENT, CaseStatus.PAYMENT_PLAN_ACTIVE, false));
        assertNull(CaseTransitionRules.problem(CaseStatus.PAYMENT_PLAN_ACTIVE, CaseStatus.OPEN, false));
    }

    @Test
    void settledNeedsNothingOutstanding() {
        assertFalse(CaseTransitionRules.allowedTargets(CaseStatus.OPEN, false).contains(CaseStatus.SETTLED));
        assertTrue(CaseTransitionRules.allowedTargets(CaseStatus.OPEN, true).contains(CaseStatus.SETTLED));
        assertEquals("A case can only be settled when nothing is outstanding.", CaseTransitionRules.problem(CaseStatus.OPEN, CaseStatus.SETTLED, false));
    }

    @Test
    void statesOwnedByAnotherActionCannotBeChosen() {
        assertEquals("A case goes into dispute when a dispute is opened on it.", CaseTransitionRules.problem(CaseStatus.OPEN, CaseStatus.DISPUTED, true));
        assertEquals("Start a legal handover instead.", CaseTransitionRules.problem(CaseStatus.OPEN, CaseStatus.HANDED_TO_LEGAL, true));
        assertEquals("Use Write off instead.", CaseTransitionRules.problem(CaseStatus.DEMAND_SENT, CaseStatus.WRITTEN_OFF, true));
        assertEquals("Use Close case instead.", CaseTransitionRules.problem(CaseStatus.OPEN, CaseStatus.CLOSED, true));
    }

    @Test
    void disputedAndLegalAndFinishedCasesCannotBeMovedByHand() {
        for (CaseStatus from : new CaseStatus[]{CaseStatus.DISPUTED, CaseStatus.HANDED_TO_LEGAL, CaseStatus.WRITTEN_OFF, CaseStatus.CLOSED}) {
            assertTrue(CaseTransitionRules.allowedTargets(from, true).isEmpty());
            assertNotNull(CaseTransitionRules.problem(from, CaseStatus.OPEN, true));
        }
        assertEquals("Resolve the dispute first; the case then returns to its earlier status.", CaseTransitionRules.problem(CaseStatus.DISPUTED, CaseStatus.OPEN, true));
    }

    @Test
    void aSettledCaseCanOnlyBeReopened() {
        assertEquals(EnumSet.of(CaseStatus.OPEN), CaseTransitionRules.allowedTargets(CaseStatus.SETTLED, true));
        assertNull(CaseTransitionRules.problem(CaseStatus.SETTLED, CaseStatus.OPEN, true));
        assertNotNull(CaseTransitionRules.problem(CaseStatus.SETTLED, CaseStatus.DEMAND_SENT, true));
    }

    @Test
    void sameStatusIsRefusedAndEveryAllowedTargetHasNoProblem() {
        assertEquals("The case is already OPEN.", CaseTransitionRules.problem(CaseStatus.OPEN, CaseStatus.OPEN, true));
        for (CaseStatus from : CaseStatus.values()) {
            for (boolean zero : new boolean[]{true, false}) {
                Set<CaseStatus> ok = CaseTransitionRules.allowedTargets(from, zero);
                for (CaseStatus to : CaseStatus.values()) {
                    boolean noProblem = CaseTransitionRules.problem(from, to, zero) == null;
                    assertEquals(ok.contains(to), noProblem, from + " -> " + to);
                }
            }
        }
    }
}

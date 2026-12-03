package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.ClientLifecycleRules.Facts;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.accountant.application.internal.ClientLifecycleRules.*;

class ClientLifecycleRulesTest {
    private static final Facts CLEAN = new Facts(true, true, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, 0, 0);
    private static final String WHY = "Client has moved to another firm";

    @Test void aClientWithNoRecordedStageIsActiveOrClosedIfDeactivated() {
        assertEquals(ACTIVE, current(null, true));
        assertEquals(CLOSED, current(null, false));
        assertEquals(PAUSED, current(PAUSED, true));
        assertEquals(PAUSED, current(PAUSED, false));
    }

    @Test void onlyAnUntrackedActiveClientCanBePutIntoOnboarding() {
        assertTrue(nextStages(ACTIVE, false).contains(ONBOARDING));
        assertFalse(nextStages(ACTIVE, true).contains(ONBOARDING));
        assertFalse(nextStages(CLOSED, false).contains(ONBOARDING));
    }

    @Test void theMovesAreTheOnesThatMakeSense() {
        assertEquals(Set.of(ACTIVE, CLOSED), nextStages(ONBOARDING, true));
        assertEquals(Set.of(PAUSED, OFFBOARDING), nextStages(ACTIVE, true));
        assertEquals(Set.of(ACTIVE, OFFBOARDING), nextStages(PAUSED, true));
        assertEquals(Set.of(CLOSED, ACTIVE), nextStages(OFFBOARDING, true));
        assertEquals(Set.of(ACTIVE), nextStages(CLOSED, true));
    }

    @Test void goingLiveNeedsFicaAndAnAcceptedLetter() {
        assertTrue(blockers(ONBOARDING, ACTIVE, CLEAN).isEmpty());
        assertEquals(2, blockers(ONBOARDING, ACTIVE, new Facts(false, false, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, 0, 0)).size());
        assertEquals(1, blockers(ONBOARDING, ACTIVE, new Facts(true, false, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, 0, 0)).size());
    }

    @Test void resumingOrReopeningIsNotBlockedByFica() {
        Facts noFica = new Facts(false, false, 0, BigDecimal.ZERO, 0, BigDecimal.ZERO, 0, 0);
        assertTrue(blockers(PAUSED, ACTIVE, noFica).isEmpty());
        assertTrue(blockers(CLOSED, ACTIVE, noFica).isEmpty());
    }

    @Test void closingNeedsAllWorkBilledPaidAndDone() {
        Facts busy = new Facts(true, true, 2, new BigDecimal("900.00"), 1, new BigDecimal("500.00"), 3, 1);
        assertEquals(4, blockers(OFFBOARDING, CLOSED, busy).size());
        assertTrue(blockers(OFFBOARDING, CLOSED, CLEAN).isEmpty());
    }

    @Test void abandoningAnOnboardingIsNotBlockedByWork() {
        Facts busy = new Facts(false, false, 2, new BigDecimal("900.00"), 1, new BigDecimal("500.00"), 3, 1);
        assertTrue(blockers(ONBOARDING, CLOSED, busy).isEmpty());
    }

    @Test void routineMovesNeedNoReasonOthersDo() {
        assertFalse(reasonRequired(ACTIVE, ONBOARDING, false));
        assertFalse(reasonRequired(ONBOARDING, ACTIVE, true));
        assertTrue(reasonRequired(ACTIVE, PAUSED, true));
        assertTrue(reasonRequired(OFFBOARDING, CLOSED, true));
        assertTrue(reasonRequired(CLOSED, ACTIVE, true));
    }

    @Test void aReasonMustBeReal() {
        assertNull(moveProblem(ACTIVE, true, PAUSED, WHY, List.of(), false, false));
        assertNotNull(moveProblem(ACTIVE, true, PAUSED, "short", List.of(), false, false));
        assertNotNull(moveProblem(ACTIVE, true, PAUSED, null, List.of(), false, false));
        assertNull(moveProblem(ONBOARDING, true, ACTIVE, null, List.of(), false, false));
    }

    @Test void aMoveThatIsNotAllowedIsRefused() {
        assertNotNull(moveProblem(CLOSED, true, PAUSED, WHY, List.of(), false, false));
        assertNotNull(moveProblem(ACTIVE, true, ONBOARDING, WHY, List.of(), false, false));
        assertNotNull(moveProblem(ACTIVE, true, "GONE", WHY, List.of(), false, false));
        assertNotNull(moveProblem(ACTIVE, true, null, WHY, List.of(), false, false));
    }

    @Test void blockersStopAMoveUnlessAPartnerOverridesWithAReason() {
        List<String> b = List.of("FICA is not complete.");
        assertNotNull(moveProblem(ONBOARDING, true, ACTIVE, null, b, false, true));
        assertNotNull(moveProblem(ONBOARDING, true, ACTIVE, WHY, b, true, false));   // not a partner
        assertNotNull(moveProblem(ONBOARDING, true, ACTIVE, null, b, true, true));   // partner, no reason
        assertNull(moveProblem(ONBOARDING, true, ACTIVE, WHY, b, true, true));
    }

    @Test void closingDeactivatesAndReactivatingRestores() {
        assertEquals(Boolean.FALSE, activeAfter(CLOSED));
        assertEquals(Boolean.TRUE, activeAfter(ACTIVE));
        assertNull(activeAfter(PAUSED));
        assertNull(activeAfter(OFFBOARDING));
        assertNull(activeAfter(ONBOARDING));
    }
}

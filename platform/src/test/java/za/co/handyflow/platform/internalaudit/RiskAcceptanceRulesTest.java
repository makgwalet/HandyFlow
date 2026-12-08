package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.RiskAcceptanceRules;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class RiskAcceptanceRulesTest {
    static final LocalDate TODAY = LocalDate.of(2026, 12, 8);
    static final String REASON = "Cost of fixing the legacy interface outweighs the exposure";
    static final UUID ASKER = UUID.randomUUID(), OWNER = UUID.randomUUID(), OTHER = UUID.randomUUID();

    @Test
    void aValidRequestHasNoProblem() {
        assertNull(RiskAcceptanceRules.requestProblem("OPEN", REASON, TODAY.plusDays(180), TODAY));
        assertNull(RiskAcceptanceRules.requestProblem("OPEN", REASON, TODAY.plusDays(365), TODAY));
    }

    @Test
    void onlyAnOpenRiskCanBeAccepted() {
        assertTrue(RiskAcceptanceRules.requestProblem("ACCEPTED", REASON, TODAY.plusDays(10), TODAY).contains("open"));
        assertNotNull(RiskAcceptanceRules.requestProblem("CLOSED", REASON, TODAY.plusDays(10), TODAY));
    }

    @Test
    void theReasonIsTwentyToFiveHundredCharacters() {
        assertNotNull(RiskAcceptanceRules.requestProblem("OPEN", null, TODAY.plusDays(10), TODAY));
        assertNotNull(RiskAcceptanceRules.requestProblem("OPEN", "too short a reason", TODAY.plusDays(10), TODAY));
        assertNotNull(RiskAcceptanceRules.requestProblem("OPEN", "x".repeat(501), TODAY.plusDays(10), TODAY));
    }

    @Test
    void theEndDateIsInTheFutureAndAtMostAYearAway() {
        assertNotNull(RiskAcceptanceRules.requestProblem("OPEN", REASON, null, TODAY));
        assertNotNull(RiskAcceptanceRules.requestProblem("OPEN", REASON, TODAY, TODAY));
        assertNotNull(RiskAcceptanceRules.requestProblem("OPEN", REASON, TODAY.minusDays(1), TODAY));
        assertTrue(RiskAcceptanceRules.requestProblem("OPEN", REASON, TODAY.plusDays(366), TODAY).contains("at most a year"));
    }

    @Test
    void someoneElseMayAcceptWithoutAReason() {
        assertTrue(RiskAcceptanceRules.approval(ASKER, OWNER, OTHER, null).allowed());
        assertFalse(RiskAcceptanceRules.approval(ASKER, OWNER, OTHER, null).waived());
    }

    @Test
    void theRiskOwnerOrTheAskerNeedsARecordedReason() {
        var owner = RiskAcceptanceRules.approval(ASKER, OWNER, OWNER, null);
        assertFalse(owner.allowed());
        assertEquals("SEGREGATION_OF_DUTIES", owner.code());
        assertTrue(owner.message().contains("own this risk"));
        var asker = RiskAcceptanceRules.approval(ASKER, OWNER, ASKER, "short");
        assertFalse(asker.allowed());
        assertTrue(asker.message().contains("asked"));
        var waived = RiskAcceptanceRules.approval(ASKER, OWNER, OWNER, "Only audit administrator available this quarter");
        assertTrue(waived.allowed() && waived.waived());
    }

    @Test
    void aRiskWithNoOwnerIsOnlyConflictedWhenTheAskerApproves() {
        assertTrue(RiskAcceptanceRules.approval(ASKER, null, OTHER, null).allowed());
        assertFalse(RiskAcceptanceRules.approval(ASKER, null, ASKER, null).allowed());
    }

    @Test
    void rejectingNeedsANote() {
        assertNotNull(RiskAcceptanceRules.rejectProblem(" "));
        assertNull(RiskAcceptanceRules.rejectProblem("Exposure is larger than described"));
    }

    @Test
    void anAcceptanceExpiresTheDayAfterItsEndDate() {
        assertFalse(RiskAcceptanceRules.expired(TODAY, TODAY));
        assertTrue(RiskAcceptanceRules.expired(TODAY.minusDays(1), TODAY));
        assertFalse(RiskAcceptanceRules.expired(null, TODAY));
    }

    @Test
    void theOwnerIsRemindedThirtySevenAndOneDaysBefore() {
        for (int d : new int[]{30, 7, 1}) assertTrue(RiskAcceptanceRules.reminderDue(TODAY.plusDays(d), TODAY), "day " + d);
        for (int d : new int[]{0, 2, 15, 29, 31}) assertFalse(RiskAcceptanceRules.reminderDue(TODAY.plusDays(d), TODAY), "day " + d);
        assertFalse(RiskAcceptanceRules.reminderDue(null, TODAY));
    }
}

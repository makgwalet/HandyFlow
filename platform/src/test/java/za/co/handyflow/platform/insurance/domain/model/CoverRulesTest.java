package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurance.domain.model.CoverRules.State;
import za.co.handyflow.platform.insurance.domain.model.CoverRules.Term;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CoverRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static Term t(String status, int startOffset, int endOffset) { return new Term(status, TODAY.plusDays(startOffset), TODAY.plusDays(endOffset)); }

    @Test void noPolicyMeansNoCover() { assertEquals(State.NONE, CoverRules.stateFor(List.of(), TODAY)); }
    @Test void anActiveTermInForceCovers() { assertEquals(State.COVERED, CoverRules.stateFor(List.of(t("ACTIVE", -100, 100)), TODAY)); }
    @Test void lastDayOfCoverStillCounts() { assertEquals(State.COVERED, CoverRules.stateFor(List.of(t("ACTIVE", -100, 0)), TODAY)); }
    @Test void firstDayOfCoverCounts() { assertEquals(State.COVERED, CoverRules.stateFor(List.of(t("ACTIVE", 0, 100)), TODAY)); }
    @Test void aTermThatEndedYesterdayDoesNot() { assertEquals(State.NONE, CoverRules.stateFor(List.of(t("ACTIVE", -100, -1)), TODAY)); }
    @Test void lapsedIsNotCover() { assertEquals(State.LAPSED, CoverRules.stateFor(List.of(t("LAPSED", -100, 100)), TODAY)); }
    @Test void aCoveredTermBeatsALapsedOne() { assertEquals(State.COVERED, CoverRules.stateFor(List.of(t("LAPSED", -100, 100), t("ACTIVE", -50, 50)), TODAY)); }
    @Test void aScheduledTermOnlyStartsLater() { assertEquals(State.STARTS_LATER, CoverRules.stateFor(List.of(t("SCHEDULED", 5, 370)), TODAY)); }
    @Test void cancelledAndExpiredPoliciesNeverCount() {
        assertEquals(State.NONE, CoverRules.stateFor(List.of(t("CANCELLED", -100, 100), t("EXPIRED", -100, 100), t("RENEWED", -100, 100)), TODAY));
    }

    @Test void coveredUntilIsTheEndOfTheTerm() { assertEquals(TODAY.plusDays(100), CoverRules.coveredUntil(List.of(t("ACTIVE", -100, 100)), TODAY)); }
    @Test void coveredUntilFollowsAnEarlyRenewal() {
        // old term ends in 10 days; the renewal starts the next day and runs a year
        assertEquals(TODAY.plusDays(10 + 365), CoverRules.coveredUntil(List.of(t("ACTIVE", -355, 10), t("SCHEDULED", 11, 375)), TODAY));
    }
    @Test void coveredUntilStopsAtAGap() {
        assertEquals(TODAY.plusDays(10), CoverRules.coveredUntil(List.of(t("ACTIVE", -355, 10), t("SCHEDULED", 20, 385)), TODAY));
    }
    @Test void coveredUntilIsNullWhenNothingIsInForce() {
        assertNull(CoverRules.coveredUntil(List.of(t("LAPSED", -10, 10)), TODAY));
        assertNull(CoverRules.coveredUntil(List.of(), TODAY));
    }
}

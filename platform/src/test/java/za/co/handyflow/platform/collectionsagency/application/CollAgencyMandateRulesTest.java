package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyMandateRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyMandateRules.Mandate;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyMandateRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static Mandate m(boolean enforced, String pct, Integer months, LocalDate end) {
        return new Mandate(LocalDate.of(2026, 1, 1), end, "Consumer debts", pct == null ? null : new BigDecimal(pct), months, enforced, "MANDATE-7");
    }

    @Test
    void statusFollowsTheDates() {
        assertEquals("ACTIVE", CollAgencyMandateRules.status(m(false, null, null, null), TODAY));
        assertEquals("EXPIRING_SOON", CollAgencyMandateRules.status(m(false, null, null, TODAY.plusDays(30)), TODAY));
        assertEquals("ACTIVE", CollAgencyMandateRules.status(m(false, null, null, TODAY.plusDays(31)), TODAY));
        assertEquals("EXPIRED", CollAgencyMandateRules.status(m(false, null, null, TODAY.minusDays(1)), TODAY));
        assertEquals("NOT_STARTED", CollAgencyMandateRules.status(m(false, null, null, null), LocalDate.of(2025, 12, 31)));
    }

    @Test
    void savingNeedsSensibleValues() {
        assertNull(CollAgencyMandateRules.mandateProblem(m(true, "60", 12, null)));
        assertNotNull(CollAgencyMandateRules.mandateProblem(m(false, null, null, LocalDate.of(2025, 12, 1))));
        assertNotNull(CollAgencyMandateRules.mandateProblem(m(false, "0", null, null)));
        assertNotNull(CollAgencyMandateRules.mandateProblem(m(false, "101", null, null)));
        assertNotNull(CollAgencyMandateRules.mandateProblem(m(false, null, 0, null)));
        assertNotNull(CollAgencyMandateRules.mandateProblem(new Mandate(LocalDate.of(2026, 1, 1), null, null, null, null, true, " ")));
    }

    @Test
    void nothingIsJudgedWithoutAnEnforcedMandate() {
        assertNull(CollAgencyMandateRules.placementProblem(null, TODAY));
        assertNull(CollAgencyMandateRules.placementProblem(m(false, null, null, TODAY.minusDays(5)), TODAY));
        assertNull(CollAgencyMandateRules.planProblem(null, BigDecimal.ONE, BigDecimal.TEN, "MONTHLY", 1, TODAY, TODAY));
        assertNull(CollAgencyMandateRules.planProblem(m(false, "90", 1, null), BigDecimal.ONE, BigDecimal.TEN, "MONTHLY", 99, TODAY, TODAY));
    }

    @Test
    void placementOutsideTheDatesIsRefused() {
        Mandate ended = m(true, null, null, LocalDate.of(2026, 11, 30));
        assertNotNull(CollAgencyMandateRules.placementProblem(ended, TODAY));
        assertNull(CollAgencyMandateRules.placementProblem(ended, LocalDate.of(2026, 11, 30)));
        assertNotNull(CollAgencyMandateRules.placementProblem(ended, LocalDate.of(2025, 12, 31)));
    }

    @Test
    void planBelowTheMinimumSettlementIsRefused() {
        Mandate mm = m(true, "60", null, null);
        assertNotNull(CollAgencyMandateRules.planProblem(mm, new BigDecimal("599.99"), new BigDecimal("1000"), "MONTHLY", 6, TODAY, TODAY));
        assertNull(CollAgencyMandateRules.planProblem(mm, new BigDecimal("600.00"), new BigDecimal("1000"), "MONTHLY", 6, TODAY, TODAY));
    }

    @Test
    void planLongerThanAllowedIsRefused() {
        Mandate mm = m(true, null, 6, null);
        assertNull(CollAgencyMandateRules.planProblem(mm, BigDecimal.TEN, BigDecimal.TEN, "MONTHLY", 6, TODAY, TODAY));
        assertNotNull(CollAgencyMandateRules.planProblem(mm, BigDecimal.TEN, BigDecimal.TEN, "MONTHLY", 7, TODAY, TODAY));
        assertNotNull(CollAgencyMandateRules.planProblem(mm, BigDecimal.TEN, BigDecimal.TEN, "WEEKLY", 30, TODAY, TODAY));
        assertNull(CollAgencyMandateRules.planProblem(mm, BigDecimal.TEN, BigDecimal.TEN, "FORTNIGHTLY", 12, TODAY, TODAY));
    }

    @Test
    void planAfterExpiryIsRefused() {
        assertNotNull(CollAgencyMandateRules.planProblem(m(true, null, null, TODAY.minusDays(1)), BigDecimal.TEN, BigDecimal.TEN, "MONTHLY", 1, TODAY, TODAY));
    }
}

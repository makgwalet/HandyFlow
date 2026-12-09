package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyEntitlementRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyEntitlementRules.Mode;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyEntitlementRulesTest {
    private static final String C = CollAgencyEntitlementRules.CREDITOR_CLIENTS, A = CollAgencyEntitlementRules.ACTIVE_ACCOUNTS;

    @Test void statusBands() {
        assertEquals("NO_LIMIT", CollAgencyEntitlementRules.status(500, null));
        assertEquals("OK", CollAgencyEntitlementRules.status(7, 10));
        assertEquals("NEAR", CollAgencyEntitlementRules.status(8, 10));
        assertEquals("AT_LIMIT", CollAgencyEntitlementRules.status(10, 10));
        assertEquals("OVER", CollAgencyEntitlementRules.status(11, 10));
    }
    @Test void extraChargeOnlyPastTheAllowanceAndWhenPriced() {
        assertEquals(0, new BigDecimal("0").compareTo(CollAgencyEntitlementRules.extraCharge(10, 10, new BigDecimal("25"))));
        assertEquals(0, new BigDecimal("75").compareTo(CollAgencyEntitlementRules.extraCharge(13, 10, new BigDecimal("25"))));
        assertEquals(0, BigDecimal.ZERO.compareTo(CollAgencyEntitlementRules.extraCharge(13, 10, null)));
        assertEquals(0, BigDecimal.ZERO.compareTo(CollAgencyEntitlementRules.extraCharge(13, null, new BigDecimal("25"))));
    }
    @Test void parseDefaultsToOffAndRejectsJunk() {
        assertEquals(Mode.OFF, CollAgencyEntitlementRules.parse(null));
        assertEquals(Mode.ENFORCE, CollAgencyEntitlementRules.parse(" enforce "));
        assertThrows(IllegalArgumentException.class, () -> CollAgencyEntitlementRules.parse("nope"));
    }
    @Test void wouldExceedNeverBlocksWithoutALimit() {
        assertFalse(CollAgencyEntitlementRules.wouldExceed(1000, 1, null));
        assertFalse(CollAgencyEntitlementRules.wouldExceed(9, 1, 10));
        assertTrue(CollAgencyEntitlementRules.wouldExceed(10, 1, 10));
    }
    @Test void onlyEnforceRefusesAndOnlyClientsAndCollectors() {
        assertNull(CollAgencyEntitlementRules.refusal(Mode.OFF, C, 10, 1, 10, "Team"));
        assertNull(CollAgencyEntitlementRules.refusal(Mode.MONITOR, C, 10, 1, 10, "Team"));
        assertNull(CollAgencyEntitlementRules.refusal(Mode.ENFORCE, C, 9, 1, 10, "Team"));
        assertNull(CollAgencyEntitlementRules.refusal(Mode.ENFORCE, A, 10, 1, 10, "Team"));
        String msg = CollAgencyEntitlementRules.refusal(Mode.ENFORCE, C, 10, 1, 10, "Team");
        assertTrue(msg.contains("Team") && msg.contains("10") && msg.contains("Nothing you already have has been touched"));
    }
    @Test void limitValidation() {
        assertNull(CollAgencyEntitlementRules.limitProblem(C, 5, null));
        assertNull(CollAgencyEntitlementRules.limitProblem(C, null, null));
        assertNotNull(CollAgencyEntitlementRules.limitProblem("USERS", 5, null));
        assertNotNull(CollAgencyEntitlementRules.limitProblem(C, 0, null));
        assertNotNull(CollAgencyEntitlementRules.limitProblem(C, 5, new BigDecimal("-1")));
    }
    @Test void tierCodeValidation() {
        assertNull(CollAgencyEntitlementRules.tierCodeProblem("TEAM_5", "Team"));
        assertNotNull(CollAgencyEntitlementRules.tierCodeProblem("team", "Team"));
        assertNotNull(CollAgencyEntitlementRules.tierCodeProblem("A", "Team"));
        assertNotNull(CollAgencyEntitlementRules.tierCodeProblem("TEAM", " "));
    }
}

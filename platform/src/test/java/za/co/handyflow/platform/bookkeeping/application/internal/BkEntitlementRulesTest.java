package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkEntitlementRules.*;

class BkEntitlementRulesTest {
    @Test void statusBands() {
        assertEquals("NO_LIMIT", status(100, null));
        assertEquals("OK", status(3, 5));
        assertEquals("NEAR", status(4, 5));
        assertEquals("AT_LIMIT", status(5, 5));
        assertEquals("OVER", status(6, 5));
    }
    @Test void parseDefaultsToOffAndRejectsJunk() {
        assertEquals(Mode.OFF, parse(null));
        assertEquals(Mode.ENFORCE, parse(" enforce "));
        assertThrows(IllegalArgumentException.class, () -> parse("block"));
    }
    @Test void aMissingLimitNeverBlocks() {
        assertFalse(wouldExceed(1000, 1, null));
        assertTrue(wouldExceed(5, 1, 5));
        assertFalse(wouldExceed(4, 1, 5));
    }
    @Test void onlyEnforceRefuses() {
        assertNull(refusal(Mode.OFF, CLIENT_FILES, 5, 1, 5, "Solo"));
        assertNull(refusal(Mode.MONITOR, CLIENT_FILES, 5, 1, 5, "Solo"));
        assertNull(refusal(Mode.ENFORCE, CLIENT_FILES, 4, 1, 5, "Solo"));
        String m = refusal(Mode.ENFORCE, CLIENT_FILES, 5, 1, 5, "Solo");
        assertTrue(m.contains("Solo") && m.contains("5 active client files") && m.contains("Nothing you already have has been touched"));
    }
    @Test void suggestsTheNextTierThatFits() {
        List<Tier> tiers = List.of(new Tier("SOLO", 10, Map.of(CLIENT_FILES, 5, USERS, 1)), new Tier("STARTER", 20, Map.of(CLIENT_FILES, 20, USERS, 3)),
                new Tier("GROWTH", 30, Map.of(CLIENT_FILES, 60, USERS, 8)));
        assertEquals("STARTER", nextTierThatFits(10, tiers, Map.of(CLIENT_FILES, 6L, USERS, 1L)));
        assertEquals("GROWTH", nextTierThatFits(10, tiers, Map.of(CLIENT_FILES, 30L, USERS, 2L)));
        assertNull(nextTierThatFits(10, tiers, Map.of(CLIENT_FILES, 100L, USERS, 1L)));
    }
    @Test void extrasPastTheIncludedAllowance() {
        java.math.BigDecimal r25 = new java.math.BigDecimal("25.00");
        assertEquals(0, extraCharge(15, 15, r25).signum());
        assertEquals(0, new java.math.BigDecimal("50.00").compareTo(extraCharge(17, 15, r25)));
        assertEquals(0, extraCharge(900, null, r25).signum());
        assertEquals(0, extraCharge(900, 250, null).signum());
    }
}

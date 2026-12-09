package za.co.handyflow.platform.internalaudit.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.AuditEntitlementRules.Mode;
import za.co.handyflow.platform.internalaudit.application.internal.AuditEntitlementRules.Tier;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AuditEntitlementRulesTest {
    @Test
    void statusWarnsAtEightyAndAtOneHundredPercent() {
        assertEquals("NO_LIMIT", AuditEntitlementRules.status(500, null));
        assertEquals("OK", AuditEntitlementRules.status(11, 15));
        assertEquals("NEAR", AuditEntitlementRules.status(12, 15));
        assertEquals("AT_LIMIT", AuditEntitlementRules.status(15, 15));
        assertEquals("OVER", AuditEntitlementRules.status(16, 15));
    }

    @Test
    void onlyEnforceRefusesAndOnlyWhenAddingWouldPassTheLimit() {
        assertNull(AuditEntitlementRules.refusal(Mode.OFF, "USERS", 15, 1, 15, "Professional"));
        assertNull(AuditEntitlementRules.refusal(Mode.MONITOR, "USERS", 15, 1, 15, "Professional"));
        assertNull(AuditEntitlementRules.refusal(Mode.ENFORCE, "USERS", 14, 1, 15, "Professional"));
        assertNotNull(AuditEntitlementRules.refusal(Mode.ENFORCE, "USERS", 15, 1, 15, "Professional"));
    }

    @Test
    void noLimitNeverBlocks() {
        assertNull(AuditEntitlementRules.refusal(Mode.ENFORCE, "ACTIVE_ENGAGEMENTS", 10_000, 1, null, "Enterprise"));
    }

    @Test
    void theRefusalSaysNothingWasTouchedAndWhatToDo() {
        String m = AuditEntitlementRules.refusal(Mode.ENFORCE, "LEGAL_ENTITIES", 30, 1, 30, "Professional");
        assertTrue(m.contains("30 legal entities"));
        assertTrue(m.contains("Nothing you already have has been touched"));
        assertTrue(m.contains("larger tier"));
    }

    @Test
    void storageChecksTheIncomingFileSize() {
        assertTrue(AuditEntitlementRules.wouldExceed(990, 20, 1000));
        assertFalse(AuditEntitlementRules.wouldExceed(990, 10, 1000));
    }

    @Test
    void parseDefaultsToOffAndRejectsUnknown() {
        assertEquals(Mode.OFF, AuditEntitlementRules.parse(null));
        assertEquals(Mode.ENFORCE, AuditEntitlementRules.parse(" enforce "));
        assertThrows(IllegalArgumentException.class, () -> AuditEntitlementRules.parse("HARD"));
    }

    @Test
    void upgradeOfferIsTheNextTierTheCurrentUsageFits() {
        List<Tier> tiers = List.of(
                new Tier("SOLO", 10, Map.of("USERS", 2, "LEGAL_ENTITIES", 3, "ACTIVE_ENGAGEMENTS", 5)),
                new Tier("TEAM", 20, Map.of("USERS", 5, "LEGAL_ENTITIES", 10, "ACTIVE_ENGAGEMENTS", 15)),
                new Tier("PROFESSIONAL", 30, Map.of("USERS", 15, "LEGAL_ENTITIES", 30, "ACTIVE_ENGAGEMENTS", 50)));
        assertEquals("TEAM", AuditEntitlementRules.nextTierThatFits(10, tiers, Map.of("USERS", 3L)));
        assertEquals("PROFESSIONAL", AuditEntitlementRules.nextTierThatFits(10, tiers, Map.of("USERS", 8L)));
        assertNull(AuditEntitlementRules.nextTierThatFits(30, tiers, Map.of("USERS", 8L)));
    }
}

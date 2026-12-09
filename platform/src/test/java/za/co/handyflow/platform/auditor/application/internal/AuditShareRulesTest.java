package za.co.handyflow.platform.auditor.application.internal;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuditShareRulesTest {

    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID();

    @Test void businessWideShareIsSeenByEveryAccess() {
        assertTrue(AuditShareRules.visibleTo(null, a));
        assertTrue(AuditShareRules.visibleTo(null, null));
    }

    @Test void engagementShareIsSeenOnlyByThatEngagement() {
        assertTrue(AuditShareRules.visibleTo(a, a));
        assertFalse(AuditShareRules.visibleTo(a, b));
    }

    @Test void engagementShareIsHiddenFromAccessWithoutAnEngagement() {
        assertFalse(AuditShareRules.visibleTo(a, null));
    }
}

package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditor.application.internal.AuditShareRules;
import za.co.handyflow.platform.internalaudit.domain.model.AuditFinding;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FindingExternalScopeTest {

    private AuditFinding closed() {
        AuditFinding f = AuditFinding.create(UUID.randomUUID(), UUID.randomUUID(), null, "Late reconciliations", null, null, null, "HIGH", UUID.randomUUID(), null, UUID.randomUUID());
        f.resolve();
        f.close();
        return f;
    }

    @Test void aShareWithoutAnEngagementIsForEveryAuditorAsBefore() {
        AuditFinding f = closed();
        f.share(UUID.randomUUID(), "Auditor asked");
        assertNull(f.getExternalEngagementId());
        assertTrue(AuditShareRules.visibleTo(f.getExternalEngagementId(), null));
        assertTrue(AuditShareRules.visibleTo(f.getExternalEngagementId(), UUID.randomUUID()));
    }

    @Test void aShareForAnEngagementIsSeenOnlyByAuditorsOnThatEngagement() {
        AuditFinding f = closed();
        UUID eng = UUID.randomUUID();
        f.share(UUID.randomUUID(), "For FY2026", eng);
        assertEquals(eng, f.getExternalEngagementId());
        assertTrue(AuditShareRules.visibleTo(f.getExternalEngagementId(), eng));
        assertFalse(AuditShareRules.visibleTo(f.getExternalEngagementId(), UUID.randomUUID()));
        assertFalse(AuditShareRules.visibleTo(f.getExternalEngagementId(), null));
    }

    @Test void sharingAgainChangesTheScopeAndANonClosedFindingStillCannotBeShared() {
        AuditFinding f = closed();
        UUID eng = UUID.randomUUID();
        f.share(UUID.randomUUID(), "First", eng);
        f.withdraw();
        f.share(UUID.randomUUID(), "Second");
        assertNull(f.getExternalEngagementId());
        AuditFinding open = AuditFinding.create(UUID.randomUUID(), UUID.randomUUID(), null, "t", null, null, null, "LOW", UUID.randomUUID(), null, UUID.randomUUID());
        assertThrows(IllegalStateException.class, () -> open.share(UUID.randomUUID(), "x", eng));
    }
}

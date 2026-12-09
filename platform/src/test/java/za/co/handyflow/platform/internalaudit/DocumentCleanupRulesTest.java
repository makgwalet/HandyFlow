package za.co.handyflow.platform.internalaudit.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.DocumentCleanupRules.Gate;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DocumentCleanupRulesTest {
    private final Instant now = Instant.parse("2026-12-09T08:00:00Z");
    private final UUID owner = UUID.randomUUID(), runner = UUID.randomUUID();

    private Map<String, Gate> all() {
        Map<String, Gate> g = new HashMap<>();
        g.put("RETRIEVAL_TESTED", new Gate(now.minus(Duration.ofDays(1)), runner));
        g.put("BACKUPS_VERIFIED", new Gate(now.minus(Duration.ofDays(2)), owner));
        g.put("OWNER_APPROVAL", new Gate(now.minus(Duration.ofDays(2)), owner));
        return g;
    }

    @Test
    void everythingMetMeansNothingBlocks() {
        assertTrue(DocumentCleanupRules.blockers(0, 0, 0, all(), now, runner).isEmpty());
    }

    @Test
    void unfinishedFilesBlock() {
        assertEquals(1, DocumentCleanupRules.blockers(3, 0, 0, all(), now, runner).size());
        assertEquals(1, DocumentCleanupRules.blockers(0, 2, 0, all(), now, runner).size());
    }

    @Test
    void recentFallbacksBlock() {
        assertEquals(1, DocumentCleanupRules.blockers(0, 0, 1, all(), now, runner).size());
    }

    @Test
    void everyMissingConfirmationBlocks() {
        assertEquals(3, DocumentCleanupRules.blockers(0, 0, 0, new HashMap<>(), now, runner).size());
        Map<String, Gate> g = all(); g.remove("BACKUPS_VERIFIED");
        var b = DocumentCleanupRules.blockers(0, 0, 0, g, now, runner);
        assertEquals(1, b.size());
        assertTrue(b.get(0).contains("backup"));
    }

    @Test
    void oldConfirmationsGoStale() {
        Map<String, Gate> g = all(); g.put("OWNER_APPROVAL", new Gate(now.minus(Duration.ofDays(15)), owner));
        assertEquals(1, DocumentCleanupRules.blockers(0, 0, 0, g, now, runner).size());
        g.put("OWNER_APPROVAL", new Gate(now.minus(Duration.ofDays(14)), owner));
        assertTrue(DocumentCleanupRules.blockers(0, 0, 0, g, now, runner).isEmpty());
    }

    @Test
    void theApproverCannotAlsoRelease() {
        var b = DocumentCleanupRules.blockers(0, 0, 0, all(), now, owner);
        assertEquals(1, b.size());
        assertTrue(b.get(0).contains("someone other"));
    }

    @Test
    void rollbackPeriodMustBeOver() {
        assertFalse(DocumentCleanupRules.pastRollbackPeriod(now.minus(Duration.ofDays(29)), now));
        assertTrue(DocumentCleanupRules.pastRollbackPeriod(now.minus(Duration.ofDays(30)), now));
        assertFalse(DocumentCleanupRules.pastRollbackPeriod(null, now));
    }
}

package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.ClientLinkRules;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ClientLinkRulesTest {
    private static final Instant NOW = Instant.parse("2026-12-10T08:00:00Z");

    @Test
    void codeHasThreeGroupsAndIsNotGuessableFromTheHash() {
        String c = ClientLinkRules.newCode(new java.util.Random(1));
        assertTrue(c.matches("[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}"));
        assertTrue(ClientLinkRules.looksLikeCode(c));
        assertTrue(ClientLinkRules.looksLikeCode(c.toLowerCase().replace("-", " ")));
        assertFalse(ClientLinkRules.looksLikeCode("ABCD-EFGH"));
        assertFalse(ClientLinkRules.looksLikeCode("ABCD-EFGH-IJK0"));
        assertEquals(64, ClientLinkRules.hash(c).length());
        assertEquals(ClientLinkRules.hash(c), ClientLinkRules.hash(c.toLowerCase().replace("-", "")));
        assertFalse(ClientLinkRules.hash(c).equals(ClientLinkRules.hash(ClientLinkRules.newCode(new java.util.Random(2)))));
        assertFalse(ClientLinkRules.newCode().equals(ClientLinkRules.newCode()));
    }

    @Test
    void acceptNeedsAFreshPendingCodeFromAnotherTenant() {
        UUID firm = UUID.randomUUID(), biz = UUID.randomUUID();
        assertNull(ClientLinkRules.acceptProblem("PENDING", NOW.plus(1, ChronoUnit.DAYS), NOW, firm, biz));
        assertNotNull(ClientLinkRules.acceptProblem("PENDING", NOW.minus(1, ChronoUnit.SECONDS), NOW, firm, biz));
        assertNotNull(ClientLinkRules.acceptProblem("ACTIVE", NOW.plus(1, ChronoUnit.DAYS), NOW, firm, biz));
        assertNotNull(ClientLinkRules.acceptProblem("ENDED", NOW.plus(1, ChronoUnit.DAYS), NOW, firm, biz));
        assertNotNull(ClientLinkRules.acceptProblem(null, null, NOW, null, biz));
        assertTrue(ClientLinkRules.acceptProblem("PENDING", NOW.plus(1, ChronoUnit.DAYS), NOW, firm, firm).contains("own business"));
        assertEquals(ClientLinkRules.acceptProblem(null, null, NOW, null, biz), ClientLinkRules.acceptProblem("ENDED", NOW.plus(1, ChronoUnit.DAYS), NOW, firm, biz));
    }

    @Test
    void accessDaysDefaultToNinetyAndStayInRange() {
        assertNull(ClientLinkRules.daysProblem(null));
        assertNull(ClientLinkRules.daysProblem(1));
        assertNull(ClientLinkRules.daysProblem(366));
        assertNotNull(ClientLinkRules.daysProblem(0));
        assertNotNull(ClientLinkRules.daysProblem(367));
        assertEquals(NOW.plus(90, ChronoUnit.DAYS), ClientLinkRules.accessEnd(NOW, null));
        assertEquals(NOW.plus(30, ChronoUnit.DAYS), ClientLinkRules.accessEnd(NOW, 30));
        assertEquals(NOW.plus(7, ChronoUnit.DAYS), ClientLinkRules.codeExpiry(NOW));
    }

    @Test
    void inviteEndCancelAndExpiry() {
        assertNull(ClientLinkRules.inviteProblem("ACTIVE", false));
        assertNotNull(ClientLinkRules.inviteProblem("INACTIVE", false));
        assertNotNull(ClientLinkRules.inviteProblem("ACTIVE", true));
        assertNull(ClientLinkRules.endProblem("ACTIVE", "Engagement finished"));
        assertNotNull(ClientLinkRules.endProblem("ACTIVE", " "));
        assertNotNull(ClientLinkRules.endProblem("PENDING", "x"));
        assertNull(ClientLinkRules.cancelProblem("PENDING"));
        assertNotNull(ClientLinkRules.cancelProblem("ACTIVE"));
        assertEquals("EXPIRED", ClientLinkRules.effective("ACTIVE", NOW.minus(1, ChronoUnit.DAYS), NOW));
        assertEquals("ACTIVE", ClientLinkRules.effective("ACTIVE", NOW.plus(1, ChronoUnit.DAYS), NOW));
        assertEquals("ENDED", ClientLinkRules.effective("ENDED", NOW.minus(1, ChronoUnit.DAYS), NOW));
    }
}

package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

class SelfServiceRulesTest {
    private final Instant now = Instant.parse("2026-11-27T08:00:00Z");

    @Test void inviteNeedsEmailAndId() {
        assertNull(SelfServiceRules.inviteProblem("a@b.co.za", "8001015009087", "ACTIVE", false));
        assertNotNull(SelfServiceRules.inviteProblem(null, "8001015009087", "ACTIVE", false));
        assertNotNull(SelfServiceRules.inviteProblem("not an email", "8001015009087", "ACTIVE", false));
        assertNotNull(SelfServiceRules.inviteProblem("a@b.co.za", null, "ACTIVE", false));
        assertNotNull(SelfServiceRules.inviteProblem("a@b.co.za", "123", "ACTIVE", false));
        assertNotNull(SelfServiceRules.inviteProblem("a@b.co.za", "8001015009087", "TERMINATED", false));
        assertNotNull(SelfServiceRules.inviteProblem("a@b.co.za", "8001015009087", "ACTIVE", true));
    }
    @Test void last4IgnoresSpacesAndCase() {
        assertEquals("9087", SelfServiceRules.last4("800101 5009 087"));
        assertEquals("AB12", SelfServiceRules.last4("ab12"));
        assertNull(SelfServiceRules.last4("abc"));
        assertNull(SelfServiceRules.last4(null));
    }
    @Test void idCheck() {
        assertTrue(SelfServiceRules.idMatches("8001015009087", "9087"));
        assertTrue(SelfServiceRules.idMatches("8001015009087", " 9087 "));
        assertTrue(SelfServiceRules.idMatches("A1234567B", "567b"));
        assertFalse(SelfServiceRules.idMatches("8001015009087", "9088"));
        assertFalse(SelfServiceRules.idMatches("8001015009087", "087"));
        assertFalse(SelfServiceRules.idMatches("8001015009087", "15009087"));
        assertFalse(SelfServiceRules.idMatches("8001015009087", null));
        assertFalse(SelfServiceRules.idMatches(null, "9087"));
    }
    @Test void inviteWindow() {
        assertNull(SelfServiceRules.registerProblem("INVITED", now.plusSeconds(60), now));
        assertNotNull(SelfServiceRules.registerProblem("INVITED", now.minusSeconds(1), now));
        assertNotNull(SelfServiceRules.registerProblem("INVITED", now, now));
        assertNotNull(SelfServiceRules.registerProblem("ACTIVE", now.plusSeconds(60), now));
        assertNotNull(SelfServiceRules.registerProblem("REVOKED", now.plusSeconds(60), now));
        assertNotNull(SelfServiceRules.registerProblem("LOCKED", now.plusSeconds(60), now));
        assertNotNull(SelfServiceRules.registerProblem("INVITED", null, now));
    }
    @Test void everyBadInviteSaysTheSame() {
        String a = SelfServiceRules.registerProblem("LOCKED", now.plusSeconds(60), now);
        String b = SelfServiceRules.registerProblem("INVITED", now.minusSeconds(60), now);
        assertEquals(a, b);
    }
    @Test void lockout() {
        assertFalse(SelfServiceRules.locksAfter(4));
        assertTrue(SelfServiceRules.locksAfter(5));
    }
    @Test void passwordRules() {
        assertNull(SelfServiceRules.passwordProblem("correct-horse-battery", "thandi@acme.co.za", "Thandi Nkosi"));
        assertNotNull(SelfServiceRules.passwordProblem("short1", "t@a.co", "T N"));
        assertNotNull(SelfServiceRules.passwordProblem("aaaaaaaaaaaa", "t@a.co", "T N"));
        assertNotNull(SelfServiceRules.passwordProblem("thandi12345678", "thandi@acme.co.za", "Thandi Nkosi"));
        assertNotNull(SelfServiceRules.passwordProblem("my-nkosi-pass-99", "x@acme.co.za", "Thandi Nkosi"));
        assertNotNull(SelfServiceRules.passwordProblem(null, null, null));
    }
    @Test void tokensAreRandomAndHashedStably() {
        String t1 = SelfServiceRules.newToken(), t2 = SelfServiceRules.newToken();
        assertFalse(t1.equals(t2));
        assertTrue(t1.length() >= 43);
        assertEquals(SelfServiceRules.hashToken(t1), SelfServiceRules.hashToken(t1));
        assertFalse(SelfServiceRules.hashToken(t1).equals(SelfServiceRules.hashToken(t2)));
        assertFalse(SelfServiceRules.hashToken(t1).contains(t1));
        assertEquals(64, SelfServiceRules.hashToken(t1).length());
    }
    @Test void bankChecks() {
        assertNull(SelfServiceRules.bankProblem("FNB", "62001234567", "250655"));
        assertNotNull(SelfServiceRules.bankProblem("", "62001234567", "250655"));
        assertNotNull(SelfServiceRules.bankProblem("FNB", "12ab", "250655"));
        assertNotNull(SelfServiceRules.bankProblem("FNB", "62001234567", "25065"));
    }
}

package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class OwnerPortalRulesTest {
    @Test void shortPasswordsAreRefused() {
        assertNotNull(OwnerPortalRules.passwordProblem(null));
        assertNotNull(OwnerPortalRules.passwordProblem("short1"));
        assertNotNull(OwnerPortalRules.passwordProblem("aaaaaaaaaaaa"));
        assertNull(OwnerPortalRules.passwordProblem("a-good-pass-2027"));
    }

    @Test void tokenHashIsStableAndNotTheToken() {
        String h = OwnerPortalRules.tokenHash("abc");
        assertEquals(64, h.length());
        assertEquals(h, OwnerPortalRules.tokenHash("abc"));
        assertFalse(h.equals(OwnerPortalRules.tokenHash("abd")));
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h);   // SHA-256 of "abc"
    }
}

package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class PrivacyRulesTest {

    @Test void anActiveClientCannotHaveItsCustomersRemoved() {
        assertEquals("CLIENT_STILL_ACTIVE", PrivacyRules.removeProblem("ACTIVE", "Glow Salon", "Glow Salon"));
    }

    @Test void theNameMustBeTypedToConfirmIgnoringCaseAndSpaces() {
        assertNull(PrivacyRules.removeProblem("INACTIVE", "  glow   SALON ", "Glow Salon"));
        assertEquals("CONFIRMATION_MISMATCH", PrivacyRules.removeProblem("INACTIVE", "Glow", "Glow Salon"));
        assertEquals("CONFIRMATION_MISMATCH", PrivacyRules.removeProblem("INACTIVE", null, "Glow Salon"));
    }

    @Test void everyProblemHasAReadableMessage() {
        assertTrue(PrivacyRules.message("CLIENT_STILL_ACTIVE").contains("Deactivate"));
        assertTrue(PrivacyRules.message("CONFIRMATION_MISMATCH").contains("exactly"));
    }

    @Test void aViewIsLoggedAgainOnlyAfterTheWindow() {
        Instant now = Instant.parse("2026-12-13T10:00:00Z");
        assertTrue(PrivacyRules.shouldLogView(null, now));
        assertFalse(PrivacyRules.shouldLogView(now.minusSeconds(60), now));
        assertTrue(PrivacyRules.shouldLogView(now.minusSeconds(600), now));
    }
}

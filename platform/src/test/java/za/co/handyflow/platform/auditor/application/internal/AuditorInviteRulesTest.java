package za.co.handyflow.platform.auditor.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AuditorInviteRulesTest {

    @Test void sameEmailIgnoringCaseAndSpacesMayAccept() {
        assertNull(AuditorInviteRules.acceptProblem("alma@firm.co.za", " Alma@Firm.co.za ", true));
    }

    @Test void differentEmailIsRefused() {
        assertNotNull(AuditorInviteRules.acceptProblem("alma@firm.co.za", "other@firm.co.za", true));
    }

    @Test void disabledAccountIsRefused() {
        assertEquals("This account has been disabled", AuditorInviteRules.acceptProblem("a@x.co", "a@x.co", false));
    }

    @Test void missingEmailIsRefused() {
        assertNotNull(AuditorInviteRules.acceptProblem(null, "a@x.co", true));
        assertNotNull(AuditorInviteRules.acceptProblem("a@x.co", null, true));
    }
}

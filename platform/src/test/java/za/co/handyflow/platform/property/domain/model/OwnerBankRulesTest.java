package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import java.time.OffsetDateTime;
import static org.junit.jupiter.api.Assertions.*;

class OwnerBankRulesTest {
    private final OffsetDateTime now = OffsetDateTime.parse("2026-12-20T10:00:00Z");

    @Test void changeNeedsA24HourWaitFirstTimeDoesNot() {
        assertEquals(now.plusHours(24), OwnerBankRules.holdUntil(now, true));
        assertNull(OwnerBankRules.holdUntil(now, false));
    }
    @Test void aWaitingChangeBlocksPayout() {
        assertNotNull(OwnerBankRules.payoutProblem(true, true, null, now));
    }
    @Test void payoutWaitsUntilTheHoldEnds() {
        assertNotNull(OwnerBankRules.payoutProblem(true, false, now.plusHours(1), now));
        assertNull(OwnerBankRules.payoutProblem(true, false, now.minusMinutes(1), now));
    }
    @Test void noAccountOrNoHoldIsFine() {
        assertNull(OwnerBankRules.payoutProblem(false, false, null, now));
        assertNull(OwnerBankRules.payoutProblem(true, false, null, now));
    }
    @Test void detectsChanges() {
        assertFalse(OwnerBankRules.changed("FNB", "250655", "1234567890", "fnb", "250655", ""));
        assertFalse(OwnerBankRules.changed("FNB", "250655", "1234567890", "FNB", "250655", "1234567890"));
        assertTrue(OwnerBankRules.changed("FNB", "250655", "1234567890", "FNB", "250655", "9999999999"));
        assertTrue(OwnerBankRules.changed("FNB", "250655", "1234567890", "ABSA", "250655", null));
        assertTrue(OwnerBankRules.changed(null, null, null, "FNB", "250655", "1234567890"));
        assertFalse(OwnerBankRules.changed(null, null, null, "", "", ""));
    }
}

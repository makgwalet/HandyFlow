package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PendingChangeApprovalRulesTest {
    @Test void priceOnlyForPeopleWhoMaySeeMoney() {
        assertEquals(new BigDecimal("1500.00"), PendingChangeApprovalRules.visiblePrice(new BigDecimal("1500.00"), true));
        assertNull(PendingChangeApprovalRules.visiblePrice(new BigDecimal("1500.00"), false));
    }

    @Test void knowsYourOwnSubmission() {
        UUID me = UUID.randomUUID();
        assertTrue(PendingChangeApprovalRules.submittedByYou(me, me));
        assertFalse(PendingChangeApprovalRules.submittedByYou(UUID.randomUUID(), me));
        assertFalse(PendingChangeApprovalRules.submittedByYou(null, me));
    }
}

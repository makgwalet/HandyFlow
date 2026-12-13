package za.co.handyflow.platform.contracting.domain;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.contracting.domain.model.ContractEmailRules;

import static org.junit.jupiter.api.Assertions.*;

class ContractEmailRulesTest {

    @Test
    void waitsLongerAfterEachFailureAndGivesUpAfterFive() {
        assertEquals(1, ContractEmailRules.delayMinutes(1));
        assertEquals(5, ContractEmailRules.delayMinutes(2));
        assertEquals(30, ContractEmailRules.delayMinutes(3));
        assertEquals(120, ContractEmailRules.delayMinutes(4));
        assertEquals(120, ContractEmailRules.delayMinutes(9));
        assertEquals("PENDING", ContractEmailRules.statusAfter(4, false));
        assertEquals("FAILED", ContractEmailRules.statusAfter(5, false));
        assertEquals("SENT", ContractEmailRules.statusAfter(1, true));
    }

    @Test
    void onlyAGivenUpEmailCanBeTriedAgain() {
        assertNull(ContractEmailRules.retryProblem("FAILED"));
        assertNotNull(ContractEmailRules.retryProblem("PENDING"));
        assertNotNull(ContractEmailRules.retryProblem("SENT"));
    }

    @Test
    void checksTheAddressAndCleansText() {
        assertTrue(ContractEmailRules.deliverable(" a@b.co "));
        assertFalse(ContractEmailRules.deliverable("not an email"));
        assertFalse(ContractEmailRules.deliverable(null));
        assertEquals("Sign this", ContractEmailRules.subject("Sign\nthis"));
        assertEquals("boom", ContractEmailRules.errorText(new RuntimeException("boom")));
        assertEquals(ContractEmailRules.MAX_ERROR, ContractEmailRules.errorText(new RuntimeException("x".repeat(500))).length());
        assertEquals("IllegalStateException", ContractEmailRules.errorText(new IllegalStateException()));
    }
}

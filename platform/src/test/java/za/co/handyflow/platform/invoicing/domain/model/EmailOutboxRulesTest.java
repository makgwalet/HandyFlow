package za.co.handyflow.platform.invoicing.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EmailOutboxRulesTest {

    @Test void anEmailIsRetriedFourTimesThenGivenUp() {
        assertEquals("SENT", EmailOutboxRules.statusAfter(1, true));
        for (int n = 1; n < 5; n++) assertEquals("PENDING", EmailOutboxRules.statusAfter(n, false), "attempt " + n);
        assertEquals("FAILED", EmailOutboxRules.statusAfter(5, false));
    }

    @Test void theWaitGrowsAndStopsGrowing() {
        assertEquals(1, EmailOutboxRules.delayMinutes(1));
        assertEquals(5, EmailOutboxRules.delayMinutes(2));
        assertEquals(30, EmailOutboxRules.delayMinutes(3));
        assertEquals(120, EmailOutboxRules.delayMinutes(4));
        assertEquals(120, EmailOutboxRules.delayMinutes(9));
        assertEquals(1, EmailOutboxRules.delayMinutes(0));
    }

    @Test void errorTextIsOneShortLine() {
        assertNull(EmailOutboxRules.errorText(null));
        assertEquals("RuntimeException", EmailOutboxRules.errorText(new RuntimeException()));
        assertEquals("a b", EmailOutboxRules.errorText(new RuntimeException("a\r\nb")));
        assertEquals(300, EmailOutboxRules.errorText(new RuntimeException("x".repeat(900))).length());
    }

    @Test void subjectsAreSingleLineAndShort() {
        assertEquals("Invoice 1", EmailOutboxRules.subject("Invoice\n1"));
        assertEquals("", EmailOutboxRules.subject(null));
        assertEquals(300, EmailOutboxRules.subject("s".repeat(500)).length());
    }

    @Test void onlyAGivenUpEmailCanBeRetried() {
        assertNull(EmailOutboxRules.retryProblem("FAILED"));
        for (String s : new String[] {"PENDING", "SENT", "ERROR"}) assertNotNull(EmailOutboxRules.retryProblem(s), s);
    }

    @Test void deliverableAddresses() {
        assertTrue(EmailOutboxRules.deliverable("a@b.co.za"));
        assertTrue(EmailOutboxRules.deliverable("  a@b.co  "));
        assertFalse(EmailOutboxRules.deliverable(null));
        assertFalse(EmailOutboxRules.deliverable("a@b"));
        assertFalse(EmailOutboxRules.deliverable("a b@c.com"));
        assertFalse(EmailOutboxRules.deliverable(("x".repeat(250)) + "@b.com"));
    }
}

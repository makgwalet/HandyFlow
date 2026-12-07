package za.co.handyflow.platform.invoicing.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EmailBounceRulesTest {
    @Test void providerWordsMapToThreeKinds() {
        for (String s : new String[]{"HARD", "hard bounce", "Hard-Bounce", "permanent", "no such user"}) assertEquals("HARD", EmailBounceRules.kindOf(s), s);
        for (String s : new String[]{"complaint", "spam", "Spam Complaint"}) assertEquals("COMPLAINT", EmailBounceRules.kindOf(s), s);
        for (String s : new String[]{"soft", "mailbox full", null, ""}) assertEquals("SOFT", EmailBounceRules.kindOf(s), String.valueOf(s));
    }

    @Test void onlyDeadAddressesAndComplaintsStopMail() {
        assertTrue(EmailBounceRules.blocksSending("HARD"));
        assertTrue(EmailBounceRules.blocksSending("COMPLAINT"));
        assertFalse(EmailBounceRules.blocksSending("SOFT"));
        assertFalse(EmailBounceRules.blocksSending(null));
    }

    @Test void addressesAreComparedInLowerCaseAndJunkIsRefused() {
        assertEquals("ap@acme.test", EmailBounceRules.normalise("  AP@Acme.TEST "));
        assertNull(EmailBounceRules.normalise("not an address"));
        assertNull(EmailBounceRules.normalise(null));
    }

    @Test void reasonsAreOneShortLine() {
        assertEquals("550 mailbox unavailable", EmailBounceRules.reason("550  mailbox\n unavailable"));
        assertNull(EmailBounceRules.reason("  "));
        assertEquals(EmailBounceRules.MAX_REASON, EmailBounceRules.reason("x".repeat(1000)).length());
    }

    @Test void labelsAreReadable() {
        assertEquals("Address does not exist", EmailBounceRules.label("HARD"));
        assertEquals("Marked as spam", EmailBounceRules.label("COMPLAINT"));
        assertTrue(EmailBounceRules.label("SOFT").contains("temporary"));
    }
}

package za.co.handyflow.platform.shared.email;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SenderIdentityTest {

    @Test void theSenderIsTheCompanyViaHandyFlow() {
        assertEquals("Acme Security via HandyFlow", SenderIdentity.displayName("Acme Security", "HandyFlow"));
        assertEquals("Acme via HandyFlow", SenderIdentity.displayName("Acme", null));
    }

    @Test void headerUnsafeCharactersAreRemoved() {
        String n = SenderIdentity.displayName("Acme\r\nBcc: x@y.com \"<evil>\"", "HandyFlow");
        assertFalse(n.contains("\r") || n.contains("\n") || n.contains("<") || n.contains("\"") || n.contains("@"));
        assertTrue(n.endsWith(" via HandyFlow"));
    }

    @Test void aLongCompanyNameIsShortenedNotTheSuffix() {
        String n = SenderIdentity.displayName("A".repeat(200), "HandyFlow");
        assertTrue(n.length() <= 60);
        assertTrue(n.endsWith(" via HandyFlow"));
    }

    @Test void aBlankCompanyIsJustThePlatform() {
        assertEquals("HandyFlow", SenderIdentity.displayName("  ", "HandyFlow"));
        assertEquals("HandyFlow", SenderIdentity.displayName(null, "HandyFlow"));
    }

    @Test void repliesGoToTheFirstValidAddress() {
        assertEquals("accounts@acme.co.za", SenderIdentity.replyTo(null, " ", "not an email", " accounts@acme.co.za ", "other@x.com"));
        assertEquals("billing@acme.co.za", SenderIdentity.replyTo("billing@acme.co.za", "info@acme.co.za"));
        assertNull(SenderIdentity.replyTo((String) null));
        assertNull(SenderIdentity.replyTo("a@b", "x y@z.com", "a@b.com\nBcc: c@d.com"));
    }

    @Test void aSubjectCannotCarryLineBreaks() {
        assertEquals("Invoice 1 from Acme Bcc: x", SenderIdentity.subject("Invoice 1 from Acme\r\nBcc: x"));
        assertTrue(SenderIdentity.subject("x".repeat(500)).length() <= 200);
        assertEquals("", SenderIdentity.subject(null));
    }
}

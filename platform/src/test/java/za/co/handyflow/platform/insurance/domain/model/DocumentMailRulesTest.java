package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DocumentMailRulesTest {
    @Test void one_clean_address_only() {
        assertNull(DocumentMailRules.addressProblem("broker@santam.co.za"));
        assertNull(DocumentMailRules.addressProblem("  a.b+c@x.io "));
        assertNotNull(DocumentMailRules.addressProblem(null));
        assertNotNull(DocumentMailRules.addressProblem(" "));
        assertNotNull(DocumentMailRules.addressProblem("a@b.co, c@d.co"));
        assertNotNull(DocumentMailRules.addressProblem("a@b.co;c@d.co"));
        assertNotNull(DocumentMailRules.addressProblem("Name <a@b.co>"));
        assertNotNull(DocumentMailRules.addressProblem("a@b.co\nBcc: x@y.co"));
        assertNotNull(DocumentMailRules.addressProblem("nobody"));
        assertNotNull(DocumentMailRules.addressProblem("a@b"));
    }

    @Test void message_length() {
        assertNull(DocumentMailRules.messageProblem(null));
        assertNull(DocumentMailRules.messageProblem("x".repeat(1000)));
        assertNotNull(DocumentMailRules.messageProblem("x".repeat(1001)));
    }

    @Test void file_names_are_safe() {
        assertEquals("policy-schedule-POL-1.pdf", DocumentMailRules.fileName("SCHEDULE", "POL-1"));
        assertEquals("proof-of-cover-A-B-C.pdf", DocumentMailRules.fileName("PROOF_OF_COVER", "A/B\\C"));
        assertEquals("claim-pack.pdf", DocumentMailRules.fileName("CLAIM_PACK", " "));
        assertEquals("renewal-comparison.pdf", DocumentMailRules.fileName("RENEWAL_COMPARISON", null));
        assertTrue(DocumentMailRules.fileName("SCHEDULE", "x".repeat(200)).length() < 100);
    }

    @Test void subject_has_no_line_breaks() {
        assertEquals("Acme: Policy schedule POL-1", DocumentMailRules.subject("SCHEDULE", "Acme", "POL-1"));
        assertEquals("Proof of cover", DocumentMailRules.subject("PROOF_OF_COVER", null, null));
        assertFalse(DocumentMailRules.subject("SCHEDULE", "Acme\r\nBcc: x@y.co", "P").contains("\n"));
    }

    @Test void body_escapes_what_people_typed() {
        String b = DocumentMailRules.body("SCHEDULE", "Acme <b>", "POL-1", "Hi <script>alert(1)</script>\nThanks");
        assertFalse(b.contains("<script>"));
        assertFalse(b.contains("<b>"));
        assertTrue(b.contains("&lt;script&gt;"));
        assertTrue(b.contains("<br>Thanks"));
        assertTrue(b.contains("policy schedule for POL-1 attached as a PDF"));
    }
}

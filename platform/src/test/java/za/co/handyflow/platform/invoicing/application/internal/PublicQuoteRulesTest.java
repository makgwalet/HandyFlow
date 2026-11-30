package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PublicQuoteRulesTest {

    @Test void nameIsTrimmedAndSingleLine() {
        assertEquals("Thandeka Dlamini", PublicQuoteRules.cleanName("  Thandeka \n  Dlamini\t"));
    }

    @Test void emptyOrOneLetterNameIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> PublicQuoteRules.cleanName(null));
        assertThrows(IllegalArgumentException.class, () -> PublicQuoteRules.cleanName("   "));
        assertThrows(IllegalArgumentException.class, () -> PublicQuoteRules.cleanName("T"));
    }

    @Test void veryLongNameIsRefusedNotCut() {
        assertThrows(IllegalArgumentException.class, () -> PublicQuoteRules.cleanName("a".repeat(201)));
        assertEquals(200, PublicQuoteRules.cleanName("a".repeat(200)).length());
    }

    @Test void reasonIsOptional() {
        assertNull(PublicQuoteRules.cleanReason(null));
        assertNull(PublicQuoteRules.cleanReason("   "));
        assertEquals("Too expensive", PublicQuoteRules.cleanReason(" Too expensive "));
    }

    @Test void reasonKeepsLineBreaksButDropsOtherControlCharacters() {
        assertEquals("a\nb", PublicQuoteRules.cleanReason("a\u0000\nb\u0007"));
    }

    @Test void overlongReasonIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> PublicQuoteRules.cleanReason("x".repeat(501)));
    }
}

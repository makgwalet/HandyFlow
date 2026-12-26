package za.co.handyflow.platform.identity.mfa;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MfaRulesTest {

    @Test @DisplayName("Ten different codes without letters that look alike")
    void codes() {
        List<String> codes = MfaRules.recoveryCodes();
        assertEquals(10, new HashSet<>(codes).size());
        for (String c : codes) assertTrue(c.matches("[A-HJKMNP-Z2-9]{5}-[A-HJKMNP-Z2-9]{5}"), c);
    }

    @Test @DisplayName("A recovery code may be typed with or without the dash, spaces and capitals")
    void typing() {
        assertEquals("K7QMX4RTPA", MfaRules.plain(" k7qmx - 4rtpa "));
        assertEquals("", MfaRules.plain(null));
        assertTrue(MfaRules.fromApp("123 456"));
        assertFalse(MfaRules.fromApp("K7QMX-4RTPA"));
        assertFalse(MfaRules.fromApp("12345"));
        assertFalse(MfaRules.fromApp(null));
    }

    @Test @DisplayName("Due after the number of days; never while no number was chosen")
    void due() {
        Instant start = Instant.parse("2026-12-27T08:00:00Z");
        assertEquals(Instant.parse("2027-01-10T08:00:00Z"), MfaRules.due(start, 14));
        assertEquals(start, MfaRules.due(start, 0));
        assertNull(MfaRules.due(start, null));
        assertNull(MfaRules.due(null, 14));
    }
}

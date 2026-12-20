package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.junit.jupiter.api.Assertions.*;

class BrokerLinkRulesTest {
    @Test void tokenFormat() {
        assertTrue(BrokerLinkRules.tokenFormatOk("a".repeat(64)));
        assertFalse(BrokerLinkRules.tokenFormatOk("a".repeat(63)));
        assertFalse(BrokerLinkRules.tokenFormatOk("A".repeat(64)));
        assertFalse(BrokerLinkRules.tokenFormatOk(null));
        assertFalse(BrokerLinkRules.tokenFormatOk("g".repeat(64)));
    }
    @Test void hashIsStableAndHex() {
        String h = BrokerLinkRules.hash("abc");
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", h);
        assertEquals(64, h.length());
    }
    @Test void problems() {
        assertNull(BrokerLinkRules.problem("Marsh", "b@x.co.za", 30));
        assertNull(BrokerLinkRules.problem("Marsh", null, 7));
        assertNull(BrokerLinkRules.problem("Marsh", " ", 90));
        assertNotNull(BrokerLinkRules.problem(" ", null, 30));
        assertNotNull(BrokerLinkRules.problem("Marsh", "nope", 30));
        assertNotNull(BrokerLinkRules.problem("Marsh", null, 45));
        assertNotNull(BrokerLinkRules.problem("Marsh", null, null));
        assertNotNull(BrokerLinkRules.problem("x".repeat(151), null, 30));
    }
    @Test void state() {
        Instant now = Instant.parse("2026-12-20T10:00:00Z");
        assertEquals("ACTIVE", BrokerLinkRules.state(now.plusSeconds(60), null, now));
        assertEquals("EXPIRED", BrokerLinkRules.state(now, null, now));
        assertEquals("REVOKED", BrokerLinkRules.state(now.plusSeconds(60), now, now));
        assertEquals("EXPIRED", BrokerLinkRules.state(null, null, now));
    }
    @Test void notesAndActor() {
        assertNotNull(BrokerLinkRules.noteProblem(" "));
        assertNotNull(BrokerLinkRules.noteProblem("x".repeat(1001)));
        assertNull(BrokerLinkRules.noteProblem("ok"));
        assertEquals("Broker: Marsh", BrokerLinkRules.actor(" Marsh "));
    }
}

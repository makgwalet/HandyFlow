package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InteractionRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-14T10:00:00Z");

    private static String problem(String ch, String dir, String out, Instant at, Integer min) {
        return InteractionRules.problem(ch, dir, out, "Thandi", "082 555 1234", at, min, "notes", NOW);
    }

    @Test void aGoodEntryHasNoProblem() {
        assertNull(problem("CALL", "IN", "BOOKED", NOW.minus(Duration.ofMinutes(10)), 4));
        assertNull(problem("call", " in ", "booked", NOW, null));
        assertNull(InteractionRules.problem("EMAIL", "OUT", "INFO_GIVEN", null, null, NOW, 0, null, NOW));
    }
    @Test void channelDirectionAndOutcomeMustBeKnown() {
        assertTrue(problem("FAX", "IN", "BOOKED", NOW, 1).contains("how the contact came in"));
        assertTrue(problem("CALL", "SIDEWAYS", "BOOKED", NOW, 1).contains("incoming or outgoing"));
        assertTrue(problem("CALL", "IN", "WON", NOW, 1).contains("what came of it"));
        assertTrue(problem(null, "IN", "BOOKED", NOW, 1).contains("how the contact came in"));
    }
    @Test void startTimeCannotBeInTheFutureOrTooFarBack() {
        assertNull(problem("CALL", "IN", "BOOKED", NOW.plus(Duration.ofMinutes(4)), 1));
        assertTrue(problem("CALL", "IN", "BOOKED", NOW.plus(Duration.ofMinutes(6)), 1).contains("future"));
        assertNull(problem("CALL", "IN", "BOOKED", NOW.minus(Duration.ofDays(31)).plusSeconds(60), 1));
        assertTrue(problem("CALL", "IN", "BOOKED", NOW.minus(Duration.ofDays(32)), 1).contains("31 days late"));
        assertTrue(problem("CALL", "IN", "BOOKED", null, 1).contains("when it started"));
    }
    @Test void lengthPhoneAndNotesAreChecked() {
        assertTrue(problem("CALL", "IN", "BOOKED", NOW, -1).contains("between 0 and 600"));
        assertTrue(problem("CALL", "IN", "BOOKED", NOW, 601).contains("between 0 and 600"));
        assertNull(problem("CALL", "IN", "BOOKED", NOW, 600));
        assertTrue(InteractionRules.problem("CALL", "IN", "BOOKED", "T", "123", NOW, 1, null, NOW).contains("too short"));
        assertTrue(InteractionRules.problem("CALL", "IN", "BOOKED", "T", null, NOW, 1, "x".repeat(2001), NOW).contains("too long"));
        assertTrue(InteractionRules.problem("CALL", "IN", "BOOKED", "x".repeat(201), null, NOW, 1, null, NOW).contains("name is too long"));
    }
    @Test void minutesBecomeSeconds() {
        assertEquals(0, InteractionRules.seconds(null));
        assertEquals(240, InteractionRules.seconds(4));
        assertEquals("CALL", InteractionRules.upper(" call "));
    }
}

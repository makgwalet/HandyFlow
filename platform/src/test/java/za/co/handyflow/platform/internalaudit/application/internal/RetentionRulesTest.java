package za.co.handyflow.platform.internalaudit.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.RetentionRules.State;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class RetentionRulesTest {
    static final LocalDate D = LocalDate.of(2026, 12, 8);

    @Test
    void yearsAreOneToThirty() {
        assertNotNull(RetentionRules.yearsProblem(0));
        assertNull(RetentionRules.yearsProblem(1));
        assertNull(RetentionRules.yearsProblem(30));
        assertNotNull(RetentionRules.yearsProblem(31));
    }

    @Test
    void retentionRunsFromTheLaterOfEndAndIssue() {
        assertEquals(LocalDate.of(2032, 3, 1), RetentionRules.retainUntil(LocalDate.of(2025, 3, 1), null, 7));
        assertEquals(LocalDate.of(2033, 1, 15), RetentionRules.retainUntil(LocalDate.of(2025, 3, 1), LocalDate.of(2026, 1, 15), 7));
        assertEquals(LocalDate.of(2032, 3, 1), RetentionRules.retainUntil(LocalDate.of(2025, 3, 1), LocalDate.of(2024, 1, 1), 7));
        assertEquals(LocalDate.of(2033, 1, 15), RetentionRules.retainUntil(null, LocalDate.of(2026, 1, 15), 7));
        assertNull(RetentionRules.retainUntil(null, null, 7));
    }

    @Test
    void aHoldAlwaysWins() {
        assertEquals(State.HELD, RetentionRules.state("CLOSED", true, D.minusYears(5), D));
        assertEquals(State.HELD, RetentionRules.state("FIELDWORK", true, null, D));
    }

    @Test
    void onlyClosedEngagementsCanBePastRetention() {
        assertEquals(State.NOT_CLOSED, RetentionRules.state("REPORTING", false, D.minusYears(5), D));
        assertEquals(State.NO_DATE, RetentionRules.state("CLOSED", false, null, D));
        assertEquals(State.WITHIN_RETENTION, RetentionRules.state("CLOSED", false, D, D));
        assertEquals(State.PAST_RETENTION, RetentionRules.state("CLOSED", false, D.minusDays(1), D));
    }

    @Test
    void reasonsNeedTenToFiveHundredCharacters() {
        assertNotNull(RetentionRules.reasonProblem(null, "Say why"));
        assertNotNull(RetentionRules.reasonProblem("short", "Say why"));
        assertNull(RetentionRules.reasonProblem("Litigation notice received", "Say why"));
        assertNotNull(RetentionRules.reasonProblem("x".repeat(501), "Say why"));
    }

    @Test
    void theHoldMessageIncludesTheReason() {
        assertTrue(RetentionRules.heldMessage("Litigation").contains("Reason: Litigation"));
        assertFalse(RetentionRules.heldMessage(null).contains("Reason"));
    }
}

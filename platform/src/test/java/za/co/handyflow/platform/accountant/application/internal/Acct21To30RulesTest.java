package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class Acct21To30RulesTest {

    // ── ACCT-23 reversal ──
    private static final LocalDate D = LocalDate.of(2026, 11, 10);

    @Test void onlyAPostedUnreversedJournalCanBeReversed() {
        assertNull(JournalReversalRules.problem("POSTED", "STANDARD", null, null, false, D, D, "Wrong account"));
        assertNotNull(JournalReversalRules.problem("PREPARED", "STANDARD", null, null, false, D, D, "Wrong account"));
        assertNotNull(JournalReversalRules.problem("POSTED", "STANDARD", UUID.randomUUID(), null, false, D, D, "Wrong account"));
        assertNotNull(JournalReversalRules.problem("POSTED", "REVERSING", null, UUID.randomUUID(), false, D, D, "Wrong account"));
        assertNotNull(JournalReversalRules.problem("POSTED", "STANDARD", null, null, true, D, D, "Wrong account"));
    }

    @Test void reversalNeedsADateNotBeforeTheJournalAndAReason() {
        assertNotNull(JournalReversalRules.problem("POSTED", "STANDARD", null, null, false, D, null, "Wrong account"));
        assertTrue(JournalReversalRules.problem("POSTED", "STANDARD", null, null, false, D, D.minusDays(1), "Wrong account").contains("before"));
        assertNotNull(JournalReversalRules.problem("POSTED", "STANDARD", null, null, false, D, D, " ab "));
        assertNotNull(JournalReversalRules.problem("POSTED", "STANDARD", null, null, false, D, D, null));
    }

    @Test void reversalReferenceFitsTheColumn() {
        assertEquals("REV-J-001", JournalReversalRules.reference("J-001"));
        assertEquals(50, JournalReversalRules.reference("X".repeat(80)).length());
        assertEquals("Reversal of J-001: typo", JournalReversalRules.description("J-001", " typo "));
    }

    // ── ACCT-26 payment reminders ──
    @Test void dunningSendsTheRightStageOnce() {
        assertEquals(0, DunningRules.stage(6, Set.of()));
        assertEquals(7, DunningRules.stage(7, Set.of()));
        assertEquals(7, DunningRules.stage(29, Set.of()));
        assertEquals(0, DunningRules.stage(29, Set.of(7)));
        assertEquals(30, DunningRules.stage(30, Set.of(7)));
        assertEquals(60, DunningRules.stage(75, Set.of(7)));
    }

    @Test void dunningNeverGoesBackwardsOrOnForever() {
        assertEquals(0, DunningRules.stage(45, Set.of(60)));
        assertEquals(0, DunningRules.stage(61, Set.of(30, 60)));
        assertEquals(60, DunningRules.stage(DunningRules.MAX_DAYS, Set.of()));
        assertEquals(0, DunningRules.stage(DunningRules.MAX_DAYS + 1, Set.of()));
    }

    // ── ACCT-25 client search ──
    @Test void searchTextIsCleanedAndEscaped() {
        assertNull(ClientSearchRules.likePattern("   "));
        assertNull(ClientSearchRules.likePattern(null));
        assertEquals("%naidoo%", ClientSearchRules.likePattern("  Naidoo "));
        assertEquals("%100!%!_x%", ClientSearchRules.likePattern("100%_x"));
        assertEquals("%a!!b%", ClientSearchRules.likePattern("a!b"));
        assertEquals(ClientSearchRules.MAX_LENGTH + 2, ClientSearchRules.likePattern("z".repeat(200)).length());
    }

    @Test void searchMatchesAnyField() {
        assertTrue(ClientSearchRules.matches("4012", java.util.Arrays.asList("Acme", null, "4012345678")));
        assertTrue(ClientSearchRules.matches("ACME", List.of("Acme Trading")));
        assertFalse(ClientSearchRules.matches("zzz", List.of("Acme")));
        assertTrue(ClientSearchRules.matches("", List.of("Acme")));
    }

    // ── ACCT-24 statement balance with credits ──
    @Test void statementBalanceTakesOffPaymentsAndCredits() {
        assertEquals(new BigDecimal("700"), GroupStatementRules.balance(new BigDecimal("1000"), new BigDecimal("200"), new BigDecimal("100")));
        assertEquals(BigDecimal.ZERO, GroupStatementRules.balance(new BigDecimal("1000"), new BigDecimal("900"), new BigDecimal("500")));
        assertEquals(new BigDecimal("900"), GroupStatementRules.balance(new BigDecimal("1000"), new BigDecimal("100"), null));
    }
}

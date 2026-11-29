package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LedgerReportRulesTest {

    private static BigDecimal n(String s) { return new BigDecimal(s); }

    private static LedgerReportRules.Line line(String date, String debit, String credit) {
        return new LedgerReportRules.Line(UUID.randomUUID(), "JE-1", LocalDate.parse(date), "d", "l",
                debit == null ? null : n(debit), credit == null ? null : n(credit));
    }

    @Test void theRunningBalanceStartsFromWhatWasBroughtForward() {
        var r = LedgerReportRules.build(n("100.00"), List.of(line("2026-01-02", "50.00", null), line("2026-01-03", null, "30.00")));
        assertEquals(0, n("150.00").compareTo(r.rows().get(0).balance()));
        assertEquals(0, n("120.00").compareTo(r.rows().get(1).balance()));
        assertEquals(0, n("120.00").compareTo(r.closing()));
        assertEquals(0, n("100.00").compareTo(r.broughtForward()));
    }

    @Test void totalsAreTheSumsOfTheLines() {
        var r = LedgerReportRules.build(null, List.of(line("2026-01-02", "50.00", null), line("2026-01-03", "5.00", "30.00")));
        assertEquals(0, n("55.00").compareTo(r.totalDebit()));
        assertEquals(0, n("30.00").compareTo(r.totalCredit()));
        assertEquals(0, n("25.00").compareTo(r.closing()));
        assertEquals(0, BigDecimal.ZERO.compareTo(r.broughtForward()));
    }

    @Test void closingIsBroughtForwardPlusDebitsMinusCredits() {
        var r = LedgerReportRules.build(n("-10.00"), List.of(line("2026-01-02", "50.00", "20.00")));
        assertEquals(0, r.broughtForward().add(r.totalDebit()).subtract(r.totalCredit()).compareTo(r.closing()));
    }

    @Test void noLinesCarriesTheBalanceForward() {
        var r = LedgerReportRules.build(n("12.00"), List.of());
        assertEquals(0, n("12.00").compareTo(r.closing()));
        assertTrue(r.rows().isEmpty());
    }

    @Test void theDatesMustBeGivenAndInOrder() {
        assertNull(LedgerReportRules.problem(LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-01")));
        assertNotNull(LedgerReportRules.problem(LocalDate.parse("2026-01-02"), LocalDate.parse("2026-01-01")));
        assertNotNull(LedgerReportRules.problem(null, LocalDate.parse("2026-01-01")));
    }
    // Decision: income and expense accounts start each financial year from nothing; the earlier profit moves to retained
    // earnings in the report (no journal), shown as a row at the year end.
    @Test void yearEndsAreOnlyThoseInsideTheReportAndBeforeItsLastDay() {
        assertEquals(List.of(LocalDate.parse("2025-12-31")), LedgerReportRules.yearEndsWithin(LocalDate.parse("2025-06-01"), LocalDate.parse("2026-03-01"), 1));
        assertTrue(LedgerReportRules.yearEndsWithin(LocalDate.parse("2025-06-01"), LocalDate.parse("2025-12-31"), 1).isEmpty());
        assertEquals(List.of(LocalDate.parse("2026-02-28"), LocalDate.parse("2027-02-28")),
                LedgerReportRules.yearEndsWithin(LocalDate.parse("2026-01-15"), LocalDate.parse("2027-04-01"), 3));
    }

    @Test void aYearEndMovesTheBalanceToRetainedEarningsAndTheNextYearStartsAtZero() {
        var r = LedgerReportRules.build(BigDecimal.ZERO, List.of(line("2025-12-20", null, "100.00"), line("2026-01-05", null, "40.00")),
                List.of(LocalDate.parse("2025-12-31")));
        assertEquals(3, r.rows().size());
        assertEquals(0, n("-100.00").compareTo(r.rows().get(0).balance()));
        var t = r.rows().get(1);
        assertTrue(LedgerReportRules.isTransfer(t.line()));
        assertEquals(LocalDate.parse("2025-12-31"), t.line().date());
        assertEquals(0, n("100.00").compareTo(t.line().debit()));
        assertEquals(0, t.balance().signum());
        assertEquals(0, n("-40.00").compareTo(r.rows().get(2).balance()));
        assertEquals(0, n("-40.00").compareTo(r.closing()));
        // the transfer is not a posting: the totals are the real lines only
        assertEquals(0, n("140.00").compareTo(r.totalCredit()));
        assertEquals(0, r.totalDebit().signum());
    }

    @Test void anExpenseBalanceIsMovedWithACredit() {
        var r = LedgerReportRules.build(BigDecimal.ZERO, List.of(line("2025-12-20", "70.00", null)), List.of(LocalDate.parse("2025-12-31")));
        assertEquals(2, r.rows().size());
        assertEquals(0, n("70.00").compareTo(r.rows().get(1).line().credit()));
        assertEquals(0, r.closing().signum());
    }

    @Test void aYearWithNothingToMoveAddsNoRow() {
        var r = LedgerReportRules.build(BigDecimal.ZERO, List.of(line("2026-01-05", "10.00", null)), List.of(LocalDate.parse("2025-12-31")));
        assertEquals(1, r.rows().size());
    }

    @Test void withoutYearEndsNothingChanges() {
        var lines = List.of(line("2025-12-20", null, "100.00"), line("2026-01-05", null, "40.00"));
        assertEquals(2, LedgerReportRules.build(BigDecimal.ZERO, lines).rows().size());
        assertEquals(0, n("-140.00").compareTo(LedgerReportRules.build(BigDecimal.ZERO, lines).closing()));
    }
}

package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStatementRules;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyStatementRules.Row;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyStatementRulesTest {
    private static int n = 0;
    private static Row row(String date, String type, String amt) {
        return new Row("t" + (n++), LocalDate.parse(date), Instant.parse("2026-01-01T00:00:00Z").plusSeconds(n), type, new BigDecimal(amt), "R" + n, "ACC-1", null);
    }
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void openingBalanceCarriesForwardAndLinesRunTotal() {
        var rows = List.of(row("2026-10-20", "RECEIPT", "1000.00"), row("2026-11-02", "RECEIPT", "500.00"),
                row("2026-11-10", "REMITTANCE", "900.00"), row("2026-11-12", "RECEIPT", "200.00"), row("2026-12-05", "RECEIPT", "50.00"));
        var s = CollAgencyStatementRules.build(rows, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        assertEquals(0, d("1000.00").compareTo(s.openingBalance()));
        assertEquals(0, d("700.00").compareTo(s.received()));
        assertEquals(0, d("900.00").compareTo(s.paidToClient()));
        assertEquals(0, d("800.00").compareTo(s.closingBalance()));
        assertEquals(3, s.lines().size());
        assertEquals(0, d("1500.00").compareTo(s.lines().get(0).balanceAfter()));
        assertEquals(0, d("-900.00").compareTo(s.lines().get(1).signedAmount()));
    }

    @Test
    void openingPlusMovementsEqualsClosing() {
        var rows = List.of(row("2026-11-02", "RECEIPT", "500.00"), row("2026-11-03", "REVERSAL", "500.00"), row("2026-11-04", "RECEIPT", "75.50"));
        var s = CollAgencyStatementRules.build(rows, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        assertEquals(0, s.openingBalance().add(s.received()).subtract(s.reversed()).subtract(s.paidToClient()).compareTo(s.closingBalance()));
        assertEquals(0, d("500.00").compareTo(s.reversed()));
    }

    @Test
    void refundToADebtorLowersTheBalanceAndIsTotalledSeparately() {
        var rows = List.of(row("2026-11-02", "RECEIPT", "500.00"), row("2026-11-05", "REFUND", "80.00"));
        var s = CollAgencyStatementRules.build(rows, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        assertEquals(0, d("80.00").compareTo(s.refundedToDebtors()));
        assertEquals(0, d("420.00").compareTo(s.closingBalance()));
        assertEquals("Refunded to a debtor who overpaid", s.lines().get(1).description());
    }

    @Test
    void emptyPeriodShowsTheBalanceCarriedForward() {
        var s = CollAgencyStatementRules.build(List.of(row("2026-01-05", "RECEIPT", "300.00")), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        assertTrue(s.lines().isEmpty());
        assertEquals(0, d("300.00").compareTo(s.openingBalance()));
        assertEquals(0, d("300.00").compareTo(s.closingBalance()));
    }

    @Test
    void firstAndLastDayAreIncluded() {
        var s = CollAgencyStatementRules.build(List.of(row("2026-11-01", "RECEIPT", "10.00"), row("2026-11-30", "RECEIPT", "20.00")), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30));
        assertEquals(2, s.lines().size());
    }

    @Test
    void periodIsValidated() {
        assertNull(CollAgencyStatementRules.periodProblem(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30)));
        assertNotNull(CollAgencyStatementRules.periodProblem(LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 1)));
        assertNotNull(CollAgencyStatementRules.periodProblem(null, LocalDate.of(2026, 11, 1)));
        assertNotNull(CollAgencyStatementRules.periodProblem(LocalDate.of(2020, 1, 1), LocalDate.of(2026, 11, 1)));
    }
}

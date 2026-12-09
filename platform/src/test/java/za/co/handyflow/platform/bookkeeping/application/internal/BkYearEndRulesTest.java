package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.bookkeeping.application.internal.BkYearEndRules.*;

class BkYearEndRulesTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }
    private static Balance bal(String code, String type, String net) { return new Balance(UUID.randomUUID(), code, code + " name", type, b(net)); }
    private static final UUID RE = UUID.randomUUID();

    @Test void theYearRunsTwelveMonthsToTheEndMonth() {
        Range r = range(2, 2027);
        assertEquals(LocalDate.of(2026, 3, 1), r.from());
        assertEquals(LocalDate.of(2027, 2, 28), r.to());
        assertEquals(LocalDate.of(2024, 2, 29), range(2, 2024).to());
        assertEquals(LocalDate.of(2026, 1, 1), range(12, 2026).from());
        assertEquals("YEAR END CLOSE FY2027", reference(2027));
    }
    @Test void aProfitIsClosedToRetainedEarningsAndBalances() {
        Closing c = closing(List.of(bal("4000", "REVENUE", "-1000.00"), bal("6000", "EXPENSE", "400.00"), bal("6100", "EXPENSE", "100.00")), RE);
        assertEquals(0, b("500.00").compareTo(c.netProfit()));
        assertEquals(0, b("1000.00").compareTo(c.revenue()));
        assertEquals(0, b("500.00").compareTo(c.expenses()));
        BigDecimal dr = c.lines().stream().map(l -> l.debit() == null ? BigDecimal.ZERO : l.debit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cr = c.lines().stream().map(l -> l.credit() == null ? BigDecimal.ZERO : l.credit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, dr.compareTo(cr));
        Line last = c.lines().get(c.lines().size() - 1);
        assertEquals(RE, last.accountId());
        assertEquals(0, b("500.00").compareTo(last.credit()));
        assertNull(last.debit());
    }
    @Test void aLossIsDebitedToRetainedEarnings() {
        Closing c = closing(List.of(bal("4000", "REVENUE", "-100.00"), bal("6000", "EXPENSE", "250.00")), RE);
        assertEquals(0, b("-150.00").compareTo(c.netProfit()));
        Line last = c.lines().get(c.lines().size() - 1);
        assertEquals(0, b("150.00").compareTo(last.debit()));
        assertNull(last.credit());
    }
    @Test void zeroBalancesAndOtherTypesAreIgnored() {
        Closing c = closing(List.of(bal("4000", "REVENUE", "0.00"), bal("1000", "ASSET", "50.00")), RE);
        assertTrue(c.lines().isEmpty());
        assertEquals(0, c.netProfit().signum());
    }
    @Test void aBreakEvenYearStillClosesEachAccountWithoutARetainedEarningsLine() {
        Closing c = closing(List.of(bal("4000", "REVENUE", "-100.00"), bal("6000", "EXPENSE", "100.00")), RE);
        assertEquals(2, c.lines().size());
        assertTrue(c.lines().stream().noneMatch(l -> RE.equals(l.accountId())));
    }
    @Test void whyADraftCannotBeMadeYet() {
        assertTrue(problem(false, true, false, true, true, "3100").contains("year end month"));
        assertTrue(problem(true, true, true, true, true, "3100").contains("already been drafted"));
        assertTrue(problem(true, true, false, true, false, "3100").contains("3100"));
        assertTrue(problem(true, false, false, true, true, "3100").contains("last month"));
        assertTrue(problem(true, true, false, false, true, "3100").contains("no revenue or expense"));
        assertNull(problem(true, true, false, true, true, "3100"));
    }
    @Test void warningsAreSpecificAndOnlyWhenNeeded() {
        assertTrue(warnings(new Counts(0, 0, 0)).isEmpty());
        List<String> w = warnings(new Counts(1, 3, 2));
        assertEquals(3, w.size());
        assertTrue(w.get(0).startsWith("1 draft journal in this year is not posted"));
        assertTrue(w.get(1).startsWith("3 bank lines"));
        assertTrue(w.get(2).startsWith("2 earlier months"));
    }
    @Test void theDefaultYearIsTheMostRecentOneToHaveEnded() {
        assertEquals(2026, defaultEndYear(2, LocalDate.of(2026, 12, 9)));
        assertEquals(2026, defaultEndYear(12, LocalDate.of(2026, 12, 9)));
        assertEquals(2025, defaultEndYear(12, LocalDate.of(2026, 3, 1)));
        assertEquals(2026, defaultEndYear(3, LocalDate.of(2026, 3, 31)));
        assertEquals(2025, defaultEndYear(6, LocalDate.of(2026, 5, 31)));
    }
}

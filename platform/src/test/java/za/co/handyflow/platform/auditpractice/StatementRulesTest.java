package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.StatementRules;
import za.co.handyflow.platform.auditpractice.application.internal.StatementRules.*;
import za.co.handyflow.platform.auditpractice.application.internal.TrialBalanceRules.LeadRow;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class StatementRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static LeadRow row(String caption, String cur, String pri) { return new LeadRow(caption, 1, 1, cur == null ? null : d(cur), pri == null ? null : d(pri), null, null, 0); }
    private static final List<Def> DEFS = List.of(
            new Def("Bank", "ASSET", "Current assets", 10, null), new Def("Property", "ASSET", "Non-current assets", 5, null),
            new Def("Share capital", "EQUITY", "Equity", 1, null), new Def("Creditors", "LIABILITY", "Current liabilities", 20, null),
            new Def("Revenue", "INCOME", "Income", 1, null), new Def("Wages", "EXPENSE", "Expenses", 2, null));

    @Test
    void balancedTrialBalanceGivesStatementsThatBalance() {
        // debit minus credit: bank 1000+500, property 4000, share capital -3000, creditors -2000, revenue -1500, wages 1000
        List<LeadRow> lead = List.of(row("Bank", "1500", "200"), row("Property", "4000", "4000"), row("Share capital", "-3000", "-3000"), row("Creditors", "-2000", "-1000"), row("Revenue", "-1500", "-900"), row("Wages", "1000", "700"));
        Draft x = StatementRules.build(lead, DEFS, true, true);
        assertEquals(0, d("5500").compareTo(x.totals().assets().current()));
        assertEquals(0, d("2000").compareTo(x.totals().liabilities().current()));
        assertEquals(0, d("3000").compareTo(x.totals().equity().current()));
        assertEquals(0, d("500").compareTo(x.totals().result().current()));
        assertEquals(0, d("5500").compareTo(x.totals().equityAndLiabilities().current()));
        assertEquals(0, BigDecimal.ZERO.compareTo(x.totals().difference().current()));
        assertEquals(0, d("200").compareTo(x.totals().result().prior()));
        assertEquals(0, BigDecimal.ZERO.compareTo(x.totals().difference().prior()));
        assertTrue(x.unclassified().isEmpty());
    }

    @Test
    void sectionsFollowClassThenTheFirmsOrder() {
        List<LeadRow> lead = List.of(row("Bank", "10", "10"), row("Property", "20", "20"), row("Creditors", "-5", "-5"), row("Share capital", "-25", "-25"));
        Draft x = StatementRules.build(lead, DEFS, true, true);
        assertEquals(List.of("Non-current assets", "Current assets", "Equity", "Current liabilities"), x.position().stream().map(Section::label).toList());
        assertEquals(0, d("20").compareTo(x.position().get(0).total().current()));
        assertEquals(0, d("25").compareTo(x.position().get(2).items().get(0).current()));
    }

    @Test
    void unclassifiedCaptionsWithBalancesAreListedAndNilOnesAreNot() {
        Draft x = StatementRules.build(List.of(row("Bank", "10", null), row("Mystery", "7", null), row("Quiet", "0", "0")), DEFS, true, false);
        assertEquals(List.of("Mystery"), x.unclassified());
    }

    @Test
    void aYearWithoutATrialBalanceShowsNoFigures() {
        Draft x = StatementRules.build(List.of(row("Bank", "10", null)), DEFS, true, false);
        assertNotNull(x.totals().assets().current());
        assertNull(x.totals().assets().prior());
        assertNull(x.totals().difference().prior());
        assertNull(x.position().get(0).items().get(0).prior());
        Draft none = StatementRules.build(List.of(), DEFS, false, false);
        assertNull(none.totals().assets().current());
        assertTrue(none.position().isEmpty());
    }

    @Test
    void captionsMatchIgnoringCaseAndSpaces_andLayoutIsChecked() {
        Draft x = StatementRules.build(List.of(row("BANK ", "10", "0")), DEFS, true, true);
        assertEquals(0, d("10").compareTo(x.totals().assets().current()));
        assertNull(StatementRules.defProblem("Bank", "ASSET", "Current assets", 0));
        assertNotNull(StatementRules.defProblem("", "ASSET", "x", 0));
        assertNotNull(StatementRules.defProblem("Bank", "OTHER", "x", 0));
        assertNotNull(StatementRules.defProblem("Bank", "ASSET", " ", 0));
        assertNotNull(StatementRules.defProblem("Bank", "ASSET", "x", 10000));
    }

    @Test
    void tagElementsTravelWithTheItemsAndAreChecked() {
        List<Def> defs = List.of(new Def("Bank", "ASSET", "Current assets", 1, "ifrs-full:CashAndCashEquivalents"));
        Draft x = StatementRules.build(List.of(row("Bank", "10", "5")), defs, true, true, java.time.LocalDate.of(2026, 2, 28), java.time.LocalDate.of(2025, 2, 28));
        assertEquals("ifrs-full:CashAndCashEquivalents", x.position().get(0).items().get(0).tagElement());
        assertEquals(java.time.LocalDate.of(2026, 2, 28), x.currentPeriodEnd());
        assertEquals(java.time.LocalDate.of(2025, 2, 28), x.priorPeriodEnd());
        assertNull(StatementRules.defProblem("Bank", "ASSET", "x", 0, "ifrs-full:Cash"));
        assertNull(StatementRules.defProblem("Bank", "ASSET", "x", 0, ""));
        assertNull(StatementRules.defProblem("Bank", "ASSET", "x", 0, null));
        assertNotNull(StatementRules.defProblem("Bank", "ASSET", "x", 0, "Cash"));
        assertNotNull(StatementRules.defProblem("Bank", "ASSET", "x", 0, "a b:Cash"));
    }

    @Test
    void anOutOfBalanceTrialBalanceShowsTheDifference() {
        Draft x = StatementRules.build(List.of(row("Bank", "100", "0"), row("Share capital", "-40", "0")), DEFS, true, true);
        assertEquals(0, d("60").compareTo(x.totals().difference().current()));
    }
}

package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.TrialBalanceRules;
import za.co.handyflow.platform.auditpractice.application.internal.TrialBalanceRules.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TrialBalanceRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void aSnapshotNeedsALabelKindAndDate() {
        assertNull(TrialBalanceRules.snapshotProblem("Final TB", "CURRENT", LocalDate.of(2026, 2, 28)));
        assertNotNull(TrialBalanceRules.snapshotProblem(" ", "CURRENT", LocalDate.now()));
        assertNotNull(TrialBalanceRules.snapshotProblem("x", "OLD", LocalDate.now()));
        assertNotNull(TrialBalanceRules.snapshotProblem("x", "PRIOR", null));
    }

    @Test
    void readsATrialBalance_andReportsEveryBadLine() {
        Parsed p = TrialBalanceRules.parse("Code,Name,Debit,Credit\n1000,Bank,1 500.50,\n2000,Creditors,,1500.50\n\n3000,Equity,x,0\n1000,Bank again,1,0\n4000,Short\n");
        assertEquals(2, p.lines().size());
        assertEquals(0, d("1500.50").compareTo(p.lines().get(0).debit()));
        assertEquals(0, d("0").compareTo(p.lines().get(1).debit()));
        assertEquals(3, p.problems().size());
        assertTrue(p.problems().get(0).startsWith("Line 5"));
        assertTrue(p.problems().get(1).contains("more than once"));
        assertTrue(p.problems().get(2).startsWith("Line 7"));
        assertEquals(1, TrialBalanceRules.parse("  ").problems().size());
        assertEquals(1, TrialBalanceRules.parse("Code,Name,Debit,Credit").problems().size());
        assertEquals(1, TrialBalanceRules.parse("1\tA\t5\t0").lines().size());
    }

    @Test
    void totalsAndDifference() {
        Parsed p = TrialBalanceRules.parse("1,A,100,0\n2,B,0,60");
        assertEquals(0, d("100").compareTo(TrialBalanceRules.totalDebit(p.lines())));
        assertEquals(0, d("40").compareTo(TrialBalanceRules.difference(TrialBalanceRules.totalDebit(p.lines()), TrialBalanceRules.totalCredit(p.lines()))));
    }

    @Test
    void leadScheduleGroupsByStatementLine_andFlagsGaps() {
        List<Mapped> map = List.of(new Mapped("1000", "Bank", "Cash", true), new Mapped("1010", "Petty cash", "Cash", false), new Mapped("1100", "Debtors", "Receivables", true), new Mapped("9999", "Unused", "Other", true));
        List<Bal> cur = List.of(new Bal("1000", "Bank", d("150")), new Bal("1010", "Petty cash", d("10")), new Bal("1100", "Debtors", d("500")), new Bal("5000", "New account", d("7")));
        List<Bal> pri = List.of(new Bal("1000", "Bank", d("100")), new Bal("1100", "Debtors", d("0")), new Bal("6000", "Old account", d("-3")));
        Lead l = TrialBalanceRules.lead(map, cur, pri);
        assertEquals(3, l.rows().size());
        LeadRow cash = l.rows().stream().filter(r -> r.caption().equals("Cash")).findFirst().get();
        assertEquals(2, cash.accounts());
        assertEquals(1, cash.inScopeAccounts());
        assertEquals(0, d("160").compareTo(cash.current()));
        assertEquals(0, d("100").compareTo(cash.prior()));
        assertEquals(0, d("60").compareTo(cash.change()));
        assertEquals(0, d("60.0").compareTo(cash.changePercent()));
        LeadRow rec = l.rows().stream().filter(r -> r.caption().equals("Receivables")).findFirst().get();
        assertNull(rec.changePercent());
        LeadRow other = l.rows().stream().filter(r -> r.caption().equals("Other")).findFirst().get();
        assertEquals(1, other.withoutBalance());
        assertEquals(2, l.unmapped().size());
        assertEquals("5000", l.unmapped().get(0).code());
        assertNull(l.unmapped().get(0).prior());
        assertNull(l.unmapped().get(1).current());
    }

    @Test
    void withoutASnapshotTheFiguresAreEmpty() {
        Lead l = TrialBalanceRules.lead(List.of(new Mapped("1", "A", "Cash", true)), null, null);
        assertNull(l.rows().get(0).current());
        assertNull(l.rows().get(0).change());
        assertEquals(0, l.rows().get(0).withoutBalance());
        assertTrue(l.unmapped().isEmpty());
    }
}

package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.AccountMapRules;

import static org.junit.jupiter.api.Assertions.*;

class AccountMapRulesTest {
    @Test
    void anAccountNeedsCodeNameAndLine_andAReasonWhenOutOfScope() {
        assertNull(AccountMapRules.rowProblem("1000", "Bank", "Cash", true, null));
        assertNotNull(AccountMapRules.rowProblem(" ", "Bank", "Cash", true, null));
        assertNotNull(AccountMapRules.rowProblem("1000", "", "Cash", true, null));
        assertNotNull(AccountMapRules.rowProblem("1000", "Bank", null, true, null));
        assertNotNull(AccountMapRules.rowProblem("1000", "Bank", "Cash", false, " "));
        assertNull(AccountMapRules.rowProblem("1000", "Bank", "Cash", false, "Below trivial"));
    }

    @Test
    void readsCommaAndTabLines_skipsAHeader_andReportsBadLines() {
        AccountMapRules.Parsed p = AccountMapRules.parse("Code,Name,Statement line\n1000, Bank ,Cash and equivalents\n\n2000\tCreditors\tTrade payables\nbad line\n3000,,Revenue\n");
        assertEquals(2, p.lines().size());
        assertEquals("Bank", p.lines().get(0).name());
        assertEquals("Trade payables", p.lines().get(1).caption());
        assertEquals(2, p.problems().size());
        assertTrue(p.problems().get(0).startsWith("Line 5"));
        assertTrue(p.problems().get(1).startsWith("Line 6"));
    }

    @Test
    void furtherCommasBelongToTheStatementLine() {
        AccountMapRules.Parsed p = AccountMapRules.parse("4000,Sales,Revenue, local and export");
        assertEquals("Revenue, local and export", p.lines().get(0).caption());
    }

    @Test
    void emptyPasteIsAProblem() {
        assertEquals(1, AccountMapRules.parse("  ").problems().size());
        assertEquals(1, AccountMapRules.parse(null).problems().size());
    }
}

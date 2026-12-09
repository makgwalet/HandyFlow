package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.JournalRules;
import za.co.handyflow.platform.auditpractice.application.internal.JournalRules.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JournalRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    // 2026-02-28 is a Saturday; 2026-02-27 a Friday.
    private static final String LISTING = String.join("\n",
            "Entry no,Date,Account,Description,Debit,Credit,Posted by",
            "J1,2026-02-27,1000,Rent,5000,,anna",
            "J1,2026-02-27,2000,Rent,,5000,anna",
            "J2,2026-02-28,1000,,1234.50,,ben",
            "J2,2026-02-28,3000,Adjustment,,1000,ben",
            "J3,2026-03-02,4000,Sales,777,,anna",
            "J3,2026-03-02,1100,Sales,,777,Anna");

    private static Criteria c(boolean weekend, String round, String min, String after, String before, boolean blank, String by, String acct, boolean unbalanced, String mode) {
        return new Criteria(weekend, round == null ? null : d(round), min == null ? null : d(min), after == null ? null : LocalDate.parse(after), before == null ? null : LocalDate.parse(before), blank, by, acct, unbalanced, mode);
    }

    @Test
    void readsAListing_andReportsBadLines() {
        Parsed p = JournalRules.parse(LISTING);
        assertEquals(6, p.lines().size());
        assertTrue(p.problems().isEmpty());
        assertNull(p.lines().get(2).description());
        Parsed bad = JournalRules.parse("J1,2026-13-01,1000,x,1,0,a\nJ2,2026-01-01,1000,x,abc,0,a\nJ3,2026-01-01,1000,x,-5,0,a\nJ4,2026-01-01,1000");
        assertEquals(4, bad.problems().size());
        assertEquals(1, JournalRules.parse(" ").problems().size());
        assertEquals(1, JournalRules.parse("J1\t2026-01-01\t1000\tA, b\t5\t0\tx").lines().size());
    }

    @Test
    void checksTheCriteria() {
        assertNotNull(JournalRules.criteriaProblem(c(false, null, null, null, null, false, null, null, false, "ANY")));
        assertNull(JournalRules.criteriaProblem(c(true, null, null, null, null, false, null, null, false, null)));
        assertNotNull(JournalRules.criteriaProblem(c(false, "0", null, null, null, false, null, null, false, "ANY")));
        assertNotNull(JournalRules.criteriaProblem(c(false, null, null, "2026-03-01", "2026-02-01", false, null, null, false, "ANY")));
        assertNotNull(JournalRules.criteriaProblem(c(true, null, null, null, null, false, null, null, false, "SOME")));
        assertNull(JournalRules.importProblem("Full year journals") );
        assertNotNull(JournalRules.importProblem(" "));
    }

    @Test
    void weekendAndRoundAmountAndBlankDescription() {
        List<Line> l = JournalRules.parse(LISTING).lines();
        List<Hit> wk = JournalRules.run(l, c(true, null, null, null, null, false, null, null, false, "ANY"));
        assertEquals(1, wk.size());
        assertEquals("J2", wk.get(0).entryNo());
        List<Hit> round = JournalRules.run(l, c(false, "1000", null, null, null, false, null, null, false, "ANY"));
        assertEquals(2, round.size());
        List<Hit> blank = JournalRules.run(l, c(false, null, null, null, null, true, null, null, false, "ANY"));
        assertEquals(1, blank.size());
        assertEquals(1, blank.get(0).matchedLines());
    }

    @Test
    void allModeNeedsTheSameLineToMeetEveryCriterion() {
        List<Line> l = JournalRules.parse(LISTING).lines();
        // Round to 1000 on a weekend: J2's weekend lines are 1234.50 (not round) and 1000 (round).
        List<Hit> all = JournalRules.run(l, c(true, "1000", null, null, null, false, null, null, false, "ALL"));
        assertEquals(1, all.size());
        assertEquals(1, all.get(0).matchedLines());
        // Round and posted by anna: J1 line 1 (5000, anna) yes.
        List<Hit> annaRound = JournalRules.run(l, c(false, "1000", null, null, null, false, "ANNA", null, false, "ALL"));
        assertEquals(1, annaRound.size());
        assertEquals("J1", annaRound.get(0).entryNo());
    }

    @Test
    void unbalancedEntriesAndDateRange() {
        List<Line> l = JournalRules.parse(LISTING).lines();
        List<Hit> ub = JournalRules.run(l, c(false, null, null, null, null, false, null, null, true, "ANY"));
        assertEquals(1, ub.size());
        assertEquals("J2", ub.get(0).entryNo());
        assertTrue(ub.get(0).reasons().contains("debits do not equal credits"));
        List<Hit> range = JournalRules.run(l, c(false, null, null, "2026-02-28", "2026-03-01", false, null, null, false, "ANY"));
        assertEquals(1, range.size());
        List<Hit> acct = JournalRules.run(l, c(false, null, null, null, null, false, null, "3000", false, "ANY"));
        assertEquals("J2", acct.get(0).entryNo());
        List<Hit> min = JournalRules.run(l, c(false, null, "5000", null, null, false, null, null, false, "ANY"));
        assertEquals(1, min.size());
        assertEquals("J1", min.get(0).entryNo());
        assertTrue(JournalRules.describe(c(true, "1000", null, null, null, false, null, null, false, "ALL")).contains("; and "));
    }
}

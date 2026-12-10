package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.JournalAnalysis;
import za.co.handyflow.platform.auditpractice.application.internal.JournalRules.Line;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JournalAnalysisTest {
    private static Line dr(String e, String date, String acct, String amt) { return new Line(e, LocalDate.parse(date), acct, null, new BigDecimal(amt), BigDecimal.ZERO, null); }
    private static Line cr(String e, String date, String acct, String amt) { return new Line(e, LocalDate.parse(date), acct, null, BigDecimal.ZERO, new BigDecimal(amt), null); }

    @Test void firstDigitsAreCountedAndExpectedShareOfOneIsAboutThirty() {
        List<Line> l = List.of(dr("1", "2026-01-01", "A", "1250"), dr("2", "2026-01-01", "A", "0.19"), cr("3", "2026-01-01", "A", "980"), dr("4", "2026-01-01", "A", "0"));
        var b = JournalAnalysis.benford(l);
        assertEquals(3, b.amounts());
        assertEquals(2, b.digits().get(0).count());
        assertEquals(1, b.digits().get(8).count());
        assertEquals(30.1, b.digits().get(0).expectedPct());
        assertTrue(b.fewAmounts());
    }

    @Test void emptyListingHasNoAmountsAndNoDivisionByZero() {
        var b = JournalAnalysis.benford(List.of());
        assertEquals(0, b.amounts());
        assertEquals(0.0, b.digits().get(0).observedPct());
    }

    @Test void duplicatesNeedDifferentEntriesSameAccountSideAndAmountWithinTheWindow() {
        List<Line> l = new ArrayList<>(List.of(
                dr("J1", "2026-03-01", "6000", "500.00"), dr("J2", "2026-03-01", "6000", "500"), // same day
                dr("J3", "2026-03-04", "6000", "500"),                                           // 3 days later
                cr("J4", "2026-03-01", "6000", "500"),                                           // other side
                dr("J5", "2026-03-01", "7000", "500"),                                           // other account
                dr("J6", "2026-03-01", "8000", "75"), dr("J6", "2026-03-01", "8000", "75")));    // same entry twice
        var same = JournalAnalysis.duplicates(l, 0);
        assertEquals(1, same.groups());
        assertEquals(List.of("J1", "J2"), same.shown().get(0).entries());
        var wide = JournalAnalysis.duplicates(l, 3);
        assertEquals(List.of("J1", "J2", "J3"), wide.shown().get(0).entries());
    }

    @Test void gapsAreFoundPerPrefixAndOnlyWhereNumbersAreMissing() {
        List<Line> l = List.of(dr("J001", "2026-01-01", "A", "1"), dr("J002", "2026-01-01", "A", "1"), dr("J005", "2026-01-01", "A", "1"), dr("J009", "2026-01-01", "A", "1"),
                dr("S1", "2026-01-01", "A", "1"), dr("S2", "2026-01-01", "A", "1"), dr("X-7", "2026-01-01", "A", "1"), dr("Q9", "2026-01-01", "A", "1"));
        var g = JournalAnalysis.gaps(l);
        assertEquals(1, g.size());
        assertEquals("J", g.get(0).prefix());
        assertEquals(5, g.get(0).missing());
        assertEquals(List.of("J3 to J4", "J6 to J8"), g.get(0).missingRanges());
    }

    @Test void windowIsChecked() {
        assertNull(JournalAnalysis.windowProblem(null));
        assertNull(JournalAnalysis.windowProblem(7));
        assertNotNull(JournalAnalysis.windowProblem(-1));
        assertNotNull(JournalAnalysis.windowProblem(40));
    }
}

package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.domain.rules.VatClosingRules.Facts;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** When a VAT period may be closed, reopened, and what a closed period refuses. */
class VatClosingRulesTest {

    private static final LocalDate START = LocalDate.of(2026, 9, 1), END = LocalDate.of(2026, 10, 31);
    private static BigDecimal n(String v) { return new BigDecimal(v); }

    private static Facts ready() {
        return new Facts("OPEN", START, END, LocalDate.of(2026, 11, 3), true, n("1500.00"), n("450.00"), n("1500.00"), n("450.00"), 0, List.of());
    }
    private static Facts with(Facts f, String status, LocalDate today, boolean attached, String attOut, String attIn, String ledOut, String ledIn, long drafts, List<String> rp) {
        return new Facts(status, f.periodStart(), f.periodEnd(), today, attached, n(attOut), n(attIn), n(ledOut), n(ledIn), drafts, rp);
    }

    @Test void aFinishedPeriodWithAnAgreeingAttachedReturnCanBeClosed() {
        assertTrue(VatClosingRules.closeProblems(ready()).isEmpty());
        assertNull(VatClosingRules.closeProblem(ready()));
    }

    @Test void aPeriodThatHasNotEndedCannotBeClosed_butCanOnTheDayAfter() {
        Facts f = ready();
        assertEquals(1, VatClosingRules.closeProblems(with(f, "OPEN", END, true, "1500.00", "450.00", "1500.00", "450.00", 0, List.of())).size(), "on the last day");
        assertTrue(VatClosingRules.closeProblem(with(f, "OPEN", END, true, "1500.00", "450.00", "1500.00", "450.00", 0, List.of())).contains("2026-11-01"));
        assertTrue(VatClosingRules.closeProblems(with(f, "OPEN", END.plusDays(1), true, "1500.00", "450.00", "1500.00", "450.00", 0, List.of())).isEmpty());
    }

    @Test void theVat201MustHaveBeenAttached() {
        List<String> p = VatClosingRules.closeProblems(with(ready(), "OPEN", LocalDate.of(2026, 11, 3), false, "0", "0", "1500.00", "450.00", 0, List.of()));
        assertEquals(1, p.size());
        assertTrue(p.get(0).contains("attach"));
    }

    @Test void aLateJournalAfterAttachingStopsTheClose() {
        List<String> p = VatClosingRules.closeProblems(with(ready(), "OPEN", LocalDate.of(2026, 11, 3), true, "1500.00", "450.00", "1600.00", "450.00", 0, List.of()));
        assertEquals(1, p.size());
        assertTrue(p.get(0).contains("changed since") && p.get(0).contains("1600.00"));
        p = VatClosingRules.closeProblems(with(ready(), "OPEN", LocalDate.of(2026, 11, 3), true, "1500.00", "450.00", "1500.00", "450.10", 0, List.of()));
        assertEquals(1, p.size(), "ten cents of input VAT is enough");
    }

    @Test void draftJournalsInThePeriodAndProblemsInTheReturnAreListed() {
        List<String> p = VatClosingRules.closeProblems(with(ready(), "OPEN", LocalDate.of(2026, 11, 3), true, "1500.00", "450.00", "1500.00", "450.00", 2, List.of("Box 15 is negative")));
        assertEquals(2, p.size());
        assertTrue(p.get(0).contains("Box 15"), "the return's own problems come before the drafts");
        assertTrue(p.get(1).contains("2 journals"));
        assertTrue(VatClosingRules.closeProblems(with(ready(), "OPEN", LocalDate.of(2026, 11, 3), true, "1500.00", "450.00", "1500.00", "450.00", 1, List.of())).get(0).contains("1 journal dated in this period is"));
    }

    @Test void aPeriodThatIsNotOpenCannotBeClosedAgain() {
        for (String s : new String[]{"CLOSED", "SUBMITTED"}) {
            List<String> p = VatClosingRules.closeProblems(with(ready(), s, LocalDate.of(2026, 11, 3), true, "1500.00", "450.00", "1500.00", "450.00", 0, List.of()));
            assertEquals(List.of("This VAT period is not open"), p);
        }
    }

    // ── reopening ──────────────────────────────────────────────────────────────

    @Test void onlyAClosedPeriodCanBeReopened_withAReason_andNothingElseOpen() {
        assertNull(VatClosingRules.reopenProblem("CLOSED", "A supplier invoice was missed", null));
        assertNotNull(VatClosingRules.reopenProblem("OPEN", "A supplier invoice was missed", null));
        assertTrue(VatClosingRules.reopenProblem("SUBMITTED", "A supplier invoice was missed", null).contains("submitted"));
        assertTrue(VatClosingRules.reopenProblem("CLOSED", "A supplier invoice was missed", "2026-11-01 to 2026-12-31").contains("Another VAT period is open"));
        assertTrue(VatClosingRules.reopenProblem("CLOSED", "short", null).contains("at least 10"));
        assertTrue(VatClosingRules.reopenProblem("CLOSED", null, null).contains("at least 10"));
        assertNotNull(VatClosingRules.reopenProblem("CLOSED", "x".repeat(501), null));
    }

    // ── what a closed period refuses ───────────────────────────────────────────

    @Test void aClosedPeriodRefusesAnyDateInsideItAndNothingOutside() {
        assertNotNull(VatClosingRules.postProblem(START, START, END));
        assertNotNull(VatClosingRules.postProblem(END, START, END));
        assertNotNull(VatClosingRules.postProblem(LocalDate.of(2026, 10, 15), START, END));
        assertNull(VatClosingRules.postProblem(START.minusDays(1), START, END));
        assertNull(VatClosingRules.postProblem(END.plusDays(1), START, END));
        assertNull(VatClosingRules.postProblem(LocalDate.of(2026, 10, 15), null, null), "no closed period holds the date");
        assertNull(VatClosingRules.postProblem(null, START, END));
        assertTrue(VatClosingRules.postProblem(START, START, END).contains("reopen"));
    }
}

package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.IrregularityRules;
import za.co.handyflow.platform.auditpractice.application.internal.IrregularityRules.Tracker;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class IrregularityRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final LocalDate IDENT = LocalDate.of(2026, 12, 1);
    private static final String RI = IrregularityRules.RI;

    @Test
    void creatingNeedsACategoryADescriptionAndAPastDate() {
        assertNull(IrregularityRules.createProblem(RI, "Funds moved without approval", IDENT, TODAY));
        assertNull(IrregularityRules.createProblem("NOCLAR", "x", TODAY, TODAY));
        assertNotNull(IrregularityRules.createProblem("OTHER", "x", IDENT, TODAY));
        assertNotNull(IrregularityRules.createProblem(RI, " ", IDENT, TODAY));
        assertNotNull(IrregularityRules.createProblem(RI, "x", null, TODAY));
        assertNotNull(IrregularityRules.createProblem(RI, "x", TODAY.plusDays(1), TODAY));
        assertNotNull(IrregularityRules.createProblem(RI, "x".repeat(5001), IDENT, TODAY));
    }

    @Test
    void concludingNeedsAPartnerOrManagerAndAReason() {
        assertNull(IrregularityRules.concludeProblem(RI, "ASSESSING", "PARTNER", "Not unlawful on the facts"));
        assertNull(IrregularityRules.concludeProblem("NOCLAR", "ASSESSING", "MANAGER", "Communicated to the board"));
        assertNotNull(IrregularityRules.concludeProblem(RI, "REPORTED", "PARTNER", "x"));
        assertNotNull(IrregularityRules.concludeProblem(RI, "ASSESSING", null, "x"));
        assertNotNull(IrregularityRules.concludeProblem(RI, "ASSESSING", "PARTNER", " "));
    }

    @Test
    void firstReportIsForIrregularitiesOnlyAndNotBeforeIdentification() {
        assertNull(IrregularityRules.firstReportProblem(RI, "ASSESSING", "PARTNER", TODAY, IDENT, TODAY));
        assertNotNull(IrregularityRules.firstReportProblem("NOCLAR", "ASSESSING", "PARTNER", TODAY, IDENT, TODAY));
        assertNotNull(IrregularityRules.firstReportProblem(RI, "REPORTED", "PARTNER", TODAY, IDENT, TODAY));
        assertNotNull(IrregularityRules.firstReportProblem(RI, "ASSESSING", "SENIOR", TODAY, IDENT, TODAY));
        assertNotNull(IrregularityRules.firstReportProblem(RI, "ASSESSING", "PARTNER", null, IDENT, TODAY));
        assertNotNull(IrregularityRules.firstReportProblem(RI, "ASSESSING", "PARTNER", TODAY.plusDays(1), IDENT, TODAY));
        assertNotNull(IrregularityRules.firstReportProblem(RI, "ASSESSING", "PARTNER", IDENT.minusDays(1), IDENT, TODAY));
    }

    @Test
    void boardNoticeFollowsTheFirstReportAndIsRecordedOnce() {
        LocalDate first = LocalDate.of(2026, 12, 5);
        assertNull(IrregularityRules.boardNoticeProblem("REPORTED", first, null, "MANAGER", LocalDate.of(2026, 12, 7), TODAY));
        assertNotNull(IrregularityRules.boardNoticeProblem("ASSESSING", null, null, "MANAGER", TODAY, TODAY));
        assertNotNull(IrregularityRules.boardNoticeProblem("REPORTED", first, TODAY, "MANAGER", TODAY, TODAY));
        assertNotNull(IrregularityRules.boardNoticeProblem("REPORTED", first, null, "MANAGER", first.minusDays(1), TODAY));
        assertNotNull(IrregularityRules.boardNoticeProblem("REPORTED", first, null, null, TODAY, TODAY));
    }

    @Test
    void secondReportNeedsAnOutcomeAndFollowsTheFirst() {
        LocalDate first = LocalDate.of(2026, 11, 1);
        assertNull(IrregularityRules.secondReportProblem("REPORTED", first, "PARTNER", TODAY, "RESOLVED", null, TODAY));
        assertNotNull(IrregularityRules.secondReportProblem("REPORTED", first, "PARTNER", TODAY, null, null, TODAY));
        assertNotNull(IrregularityRules.secondReportProblem("REPORTED", first, "PARTNER", TODAY, "OTHER", null, TODAY));
        assertNotNull(IrregularityRules.secondReportProblem("REPORTED", first, "PARTNER", first.minusDays(1), "RESOLVED", null, TODAY));
        assertNotNull(IrregularityRules.secondReportProblem("CLOSED", first, "PARTNER", TODAY, "RESOLVED", null, TODAY));
    }

    @Test
    void trackerCountsThreeAndThirtyDaysFromTheFirstReport() {
        Tracker none = IrregularityRules.tracker(null, null, null, TODAY);
        assertEquals("NOT_STARTED", none.boardNotice().status());
        assertNull(none.secondReport().dueDate());

        Tracker open = IrregularityRules.tracker(LocalDate.of(2026, 12, 8), null, null, TODAY);
        assertEquals("DUE", open.boardNotice().status());
        assertEquals(LocalDate.of(2026, 12, 11), open.boardNotice().dueDate());
        assertEquals(1L, open.boardNotice().daysLeft());
        assertEquals(LocalDate.of(2027, 1, 7), open.secondReport().dueDate());
        assertFalse(IrregularityRules.needsAttention(open));

        Tracker late = IrregularityRules.tracker(LocalDate.of(2026, 12, 1), null, null, TODAY);
        assertEquals("OVERDUE", late.boardNotice().status());
        assertEquals(-6L, late.boardNotice().daysLeft());
        assertEquals("DUE", late.secondReport().status());
        assertTrue(IrregularityRules.needsAttention(late));

        Tracker done = IrregularityRules.tracker(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 4), LocalDate.of(2026, 12, 31), TODAY);
        assertEquals("DONE_ON_TIME", done.boardNotice().status());
        assertEquals("DONE_ON_TIME", done.secondReport().status());
        Tracker doneLate = IrregularityRules.tracker(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 5), LocalDate.of(2026, 12, 2), TODAY);
        assertEquals("DONE_LATE", doneLate.boardNotice().status());
        assertEquals("DONE_LATE", doneLate.secondReport().status());
        assertFalse(IrregularityRules.needsAttention(doneLate));
    }
}

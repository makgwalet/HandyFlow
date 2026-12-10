package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.FileAssemblyRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class FileAssemblyRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final LocalDate KEEP = LocalDate.of(2033, 12, 10);

    @Test
    void recordingNeedsACompletedEngagementAPartnerOrManagerAndDates() {
        assertNull(FileAssemblyRules.recordProblem("COMPLETED", false, "PARTNER", TODAY, KEEP, "Filed in the vault", TODAY));
        assertNull(FileAssemblyRules.recordProblem("ARCHIVED", false, "MANAGER", TODAY, KEEP, "x", TODAY));
        assertNotNull(FileAssemblyRules.recordProblem("REPORTING", false, "PARTNER", TODAY, KEEP, "x", TODAY));
        assertNotNull(FileAssemblyRules.recordProblem("COMPLETED", true, "PARTNER", TODAY, KEEP, "x", TODAY));
        assertNotNull(FileAssemblyRules.recordProblem("COMPLETED", false, "SENIOR", TODAY, KEEP, "x", TODAY));
        assertNotNull(FileAssemblyRules.recordProblem("COMPLETED", false, null, TODAY, KEEP, "x", TODAY));
        assertNotNull(FileAssemblyRules.recordProblem("COMPLETED", false, "PARTNER", null, KEEP, "x", TODAY));
        assertNotNull(FileAssemblyRules.recordProblem("COMPLETED", false, "PARTNER", TODAY.plusDays(1), KEEP, "x", TODAY));
        assertNotNull(FileAssemblyRules.recordProblem("COMPLETED", false, "PARTNER", TODAY, null, "x", TODAY));
        assertNotNull(FileAssemblyRules.recordProblem("COMPLETED", false, "PARTNER", TODAY, TODAY, "x", TODAY));
        assertNotNull(FileAssemblyRules.recordProblem("COMPLETED", false, "PARTNER", TODAY, KEEP, " ", TODAY));
    }

    @Test
    void retentionOnlyMovesLaterWithAReason() {
        assertNull(FileAssemblyRules.extendProblem(true, "PARTNER", KEEP, KEEP.plusYears(1), "Regulator request"));
        assertNotNull(FileAssemblyRules.extendProblem(true, "PARTNER", KEEP, KEEP, "x"));
        assertNotNull(FileAssemblyRules.extendProblem(true, "PARTNER", KEEP, KEEP.minusDays(1), "x"));
        assertNotNull(FileAssemblyRules.extendProblem(true, "PARTNER", KEEP, KEEP.plusDays(1), " "));
        assertNotNull(FileAssemblyRules.extendProblem(true, "ASSOCIATE", KEEP, KEEP.plusDays(1), "x"));
        assertNotNull(FileAssemblyRules.extendProblem(false, "PARTNER", null, KEEP, "x"));
    }

    @Test
    void dueDateIsSixtyDaysAfterTheReport() {
        assertNull(FileAssemblyRules.dueDate(null));
        assertEquals(LocalDate.of(2027, 2, 8), FileAssemblyRules.dueDate(LocalDate.of(2026, 12, 10)));
    }

    @Test
    void deadlineStatusFollowsTheReportAndTheAssemblyDate() {
        LocalDate report = LocalDate.of(2026, 12, 10);
        assertEquals("NO_REPORT", FileAssemblyRules.deadline(null, null, TODAY).status());
        FileAssemblyRules.Deadline due = FileAssemblyRules.deadline(report, null, TODAY);
        assertEquals("DUE", due.status());
        assertEquals(60L, due.daysLeft());
        assertEquals("DUE", FileAssemblyRules.deadline(report, null, LocalDate.of(2027, 2, 8)).status());
        assertEquals(0L, FileAssemblyRules.deadline(report, null, LocalDate.of(2027, 2, 8)).daysLeft());
        FileAssemblyRules.Deadline over = FileAssemblyRules.deadline(report, null, LocalDate.of(2027, 2, 10));
        assertEquals("OVERDUE", over.status());
        assertEquals(-2L, over.daysLeft());
        assertEquals("ON_TIME", FileAssemblyRules.deadline(report, LocalDate.of(2027, 2, 8), LocalDate.of(2027, 6, 1)).status());
        assertEquals("LATE", FileAssemblyRules.deadline(report, LocalDate.of(2027, 2, 9), LocalDate.of(2027, 6, 1)).status());
        assertNull(FileAssemblyRules.deadline(report, LocalDate.of(2027, 2, 9), LocalDate.of(2027, 6, 1)).daysLeft());
    }

    @Test
    void retentionBelowFiveYearsGetsAWarningButNeverABlock() {
        LocalDate report = LocalDate.of(2026, 12, 10);
        assertNull(FileAssemblyRules.retentionWarning(report, LocalDate.of(2031, 12, 10)));
        assertNull(FileAssemblyRules.retentionWarning(report, LocalDate.of(2040, 1, 1)));
        assertNotNull(FileAssemblyRules.retentionWarning(report, LocalDate.of(2031, 12, 9)));
        assertNull(FileAssemblyRules.retentionWarning(null, LocalDate.of(2027, 1, 1)));
        assertNull(FileAssemblyRules.retentionWarning(report, null));
        // the existing recording rule still accepts a short date
        assertNull(FileAssemblyRules.recordProblem("COMPLETED", false, "PARTNER", TODAY, TODAY.plusYears(2), "x", TODAY));
    }

    @Test
    void aPostAssemblyChangeNeedsAnAssembledFileAPartnerOrManagerAndTheFacts() {
        LocalDate asm = LocalDate.of(2026, 12, 10), made = LocalDate.of(2026, 12, 20), today = LocalDate.of(2027, 1, 5);
        assertNull(FileAssemblyRules.changeProblem(true, "PARTNER", asm, made, "A. Smith", "Late confirmation filed", "Received after assembly", today));
        assertNull(FileAssemblyRules.changeProblem(true, "MANAGER", asm, asm, "A. Smith", "x", "y", today));
        assertNotNull(FileAssemblyRules.changeProblem(false, "PARTNER", null, made, "A", "x", "y", today));
        assertNotNull(FileAssemblyRules.changeProblem(true, "SENIOR", asm, made, "A", "x", "y", today));
        assertNotNull(FileAssemblyRules.changeProblem(true, null, asm, made, "A", "x", "y", today));
        assertNotNull(FileAssemblyRules.changeProblem(true, "PARTNER", asm, null, "A", "x", "y", today));
        assertNotNull(FileAssemblyRules.changeProblem(true, "PARTNER", asm, today.plusDays(1), "A", "x", "y", today));
        assertNotNull(FileAssemblyRules.changeProblem(true, "PARTNER", asm, asm.minusDays(1), "A", "x", "y", today));
        assertNotNull(FileAssemblyRules.changeProblem(true, "PARTNER", asm, made, " ", "x", "y", today));
        assertNotNull(FileAssemblyRules.changeProblem(true, "PARTNER", asm, made, "A", " ", "y", today));
        assertNotNull(FileAssemblyRules.changeProblem(true, "PARTNER", asm, made, "A", "x", " ", today));
        assertNotNull(FileAssemblyRules.changeProblem(true, "PARTNER", asm, made, "A", "x".repeat(5001), "y", today));
    }
}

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
}

package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.CommitteeRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class CommitteeRulesTest {
    @Test
    void meetingsAreChecked() {
        assertNull(CommitteeRules.meetingProblem("Q1 committee", LocalDate.of(2027, 3, 1), null));
        assertNotNull(CommitteeRules.meetingProblem(" ", LocalDate.of(2027, 3, 1), null));
        assertNotNull(CommitteeRules.meetingProblem("Q1", null, null));
        assertNotNull(CommitteeRules.meetingProblem("Q1", LocalDate.of(2027, 3, 1), "x".repeat(2001)));
    }

    @Test
    void packsTakeIssuedReportsForPlannedMeetingsOnly() {
        assertNull(CommitteeRules.packProblem("PLANNED", "ISSUED"));
        assertNotNull(CommitteeRules.packProblem("PLANNED", "DRAFT"));
        assertNotNull(CommitteeRules.packProblem("PLANNED", "SUPERSEDED"));
        assertNotNull(CommitteeRules.packProblem("HELD", "ISSUED"));
        assertNull(CommitteeRules.plannedOnly("PLANNED"));
        assertNotNull(CommitteeRules.plannedOnly("CANCELLED"));
    }

    @Test
    void aMeetingIsHeldOrCancelledOnce() {
        assertNull(CommitteeRules.moveProblem("PLANNED", "HELD"));
        assertNull(CommitteeRules.moveProblem("PLANNED", "CANCELLED"));
        assertNotNull(CommitteeRules.moveProblem("PLANNED", "PLANNED"));
        assertNotNull(CommitteeRules.moveProblem("HELD", "CANCELLED"));
        assertNotNull(CommitteeRules.moveProblem("CANCELLED", "HELD"));
    }

    @Test
    void decisionsNeedAHeldMeetingAndRealText() {
        assertNull(CommitteeRules.decisionProblem("HELD", "Management to report back in June", "CFO"));
        assertNotNull(CommitteeRules.decisionProblem("PLANNED", "Management to report back in June", null));
        assertNotNull(CommitteeRules.decisionProblem("HELD", "short", null));
        assertNotNull(CommitteeRules.decisionProblem("HELD", "Management to report back in June", "x".repeat(101)));
    }

    @Test
    void doneNeedsAnExplanationAndOverdueNeedsAnOpenPastDue() {
        assertNull(CommitteeRules.doneProblem("OPEN", "Report tabled on 12 June"));
        assertNotNull(CommitteeRules.doneProblem("OPEN", "ok"));
        assertNotNull(CommitteeRules.doneProblem("DONE", "Report tabled on 12 June"));
        LocalDate today = LocalDate.of(2027, 6, 1);
        assertTrue(CommitteeRules.overdue("OPEN", LocalDate.of(2027, 5, 31), today));
        assertFalse(CommitteeRules.overdue("OPEN", today, today));
        assertFalse(CommitteeRules.overdue("DONE", LocalDate.of(2027, 5, 1), today));
        assertFalse(CommitteeRules.overdue("OPEN", null, today));
    }

    @Test
    void onlyTheHeadOfAuditChangesAnythingAndCommitteeReadersOnlyRead() throws Exception {
        String c = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/za/co/handyflow/platform/internalaudit/api/AuditCommitteeMeetingController.java"));
        int reads = 0, writes = 0;
        for (String part : c.split("(?=\\n    @(?:Get|Post|Put|Delete)Mapping)")) {
            var m = java.util.regex.Pattern.compile("^\\n    @(Get|Post|Put|Delete)Mapping").matcher(part);
            if (!m.find()) continue;
            if (m.group(1).equals("Get")) { assertTrue(part.contains("@PreAuthorize(READ)")); reads++; }
            else { assertTrue(part.contains("@PreAuthorize(HEAD)")); writes++; }
        }
        assertEquals(3, reads);
        assertEquals(8, writes);
        assertTrue(c.contains("\"hasAnyAuthority('AUDIT_COMMITTEE_READ','AUDIT_READ')\""));
        assertTrue(c.contains("\"hasAnyAuthority('AUDIT_ADMIN','AUDIT_HEAD_APPROVE')\""));
    }
}

package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Text;
import za.co.handyflow.platform.internalaudit.application.internal.CommitteeMessages;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class CommitteeMessagesTest {
    @Test
    void sayWhatHappenedAndWhere() {
        LocalDate d = LocalDate.of(2027, 2, 10);
        Text s = CommitteeMessages.scheduled("Q4 committee", d);
        assertEquals("Audit committee meeting scheduled", s.title());
        assertTrue(s.message().contains("Q4 committee") && s.message().contains("2027-02-10"));
        Text p = CommitteeMessages.packAdded("Q4 committee", d, "Stores audit");
        assertTrue(p.message().contains("Stores audit") && p.message().contains("Q4 committee"));
        Text q = CommitteeMessages.question("Thandi Nkosi", "Stores audit", "Why was the count late?");
        assertTrue(q.message().startsWith("Thandi Nkosi asked about Stores audit"));
        Text a = CommitteeMessages.answered("Stores audit", "It was moved for the audit window.");
        assertTrue(a.title().contains("answered") && a.message().contains("Stores audit"));
    }

    @Test
    void longTextIsClipped() {
        Text q = CommitteeMessages.question("A", "R", "x".repeat(500));
        assertTrue(q.message().length() < 400);
        assertTrue(q.message().endsWith("…"));
    }

    @Test
    void theNotifierIsWiredIntoTheFourActions() throws Exception {
        String meeting = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/za/co/handyflow/platform/internalaudit/application/internal/AuditCommitteeMeetingService.java"));
        String response = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/java/za/co/handyflow/platform/internalaudit/application/internal/AuditCommitteeResponseService.java"));
        assertTrue(meeting.contains("notifier.scheduled(") && meeting.contains("notifier.packAdded("));
        assertTrue(response.contains("notifier.questionRaised(") && response.contains("notifier.answered("));
    }

    @Test
    void reminderSaysHowSoonAndWhatIsInThePack() {
        LocalDate d = LocalDate.of(2027, 2, 10);
        assertEquals("Audit committee meeting today", CommitteeMessages.reminder("Q4", d, 0, 2).title());
        assertEquals("Audit committee meeting tomorrow", CommitteeMessages.reminder("Q4", d, 1, 2).title());
        assertEquals("Audit committee meeting in 3 days", CommitteeMessages.reminder("Q4", d, 3, 2).title());
        assertTrue(CommitteeMessages.reminder("Q4", d, 3, 0).message().contains("No reports are in the pack yet."));
        assertTrue(CommitteeMessages.reminder("Q4", d, 3, 1).message().contains("1 report is in the pack."));
        assertTrue(CommitteeMessages.reminder("Q4", d, 3, 4).message().contains("4 reports are in the pack."));
    }

    @Test
    void aMeetingIsRemindedOnceFromThreeDaysBefore() {
        LocalDate today = LocalDate.of(2027, 2, 7);
        assertTrue(za.co.handyflow.platform.internalaudit.application.internal.CommitteeRules.dueForReminder("PLANNED", false, today.plusDays(3), today));
        assertTrue(za.co.handyflow.platform.internalaudit.application.internal.CommitteeRules.dueForReminder("PLANNED", false, today, today));
        assertFalse(za.co.handyflow.platform.internalaudit.application.internal.CommitteeRules.dueForReminder("PLANNED", false, today.plusDays(4), today));
        assertFalse(za.co.handyflow.platform.internalaudit.application.internal.CommitteeRules.dueForReminder("PLANNED", false, today.minusDays(1), today));
        assertFalse(za.co.handyflow.platform.internalaudit.application.internal.CommitteeRules.dueForReminder("PLANNED", true, today.plusDays(1), today));
        assertFalse(za.co.handyflow.platform.internalaudit.application.internal.CommitteeRules.dueForReminder("HELD", false, today.plusDays(1), today));
        assertFalse(za.co.handyflow.platform.internalaudit.application.internal.CommitteeRules.dueForReminder("CANCELLED", false, today.plusDays(1), today));
    }
}

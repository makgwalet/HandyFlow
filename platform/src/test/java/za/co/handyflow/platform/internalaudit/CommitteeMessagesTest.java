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
}

package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source: workflows run after the caller commits in their own transaction; deleting a logged communication is checked and audited. */
class CrmWorkflowIsolationWiringTest {
    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/crm");
    private static String read(String rel) throws Exception { return Files.readString(MAIN.resolve(rel)); }

    @Test
    void workflowsRunAfterCommitInTheirOwnTransaction() throws Exception {
        String s = read("application/internal/WorkflowService.java");
        assertThat(s).contains("events.publishEvent(new WorkflowEvent(")
                .contains("phase = org.springframework.transaction.event.TransactionPhase.AFTER_COMMIT, fallbackExecution = true")
                .contains("Propagation.REQUIRES_NEW")
                .contains("if (events == null) { fireNow(");
        int i = s.indexOf("void fireNow(");
        String before = s.substring(Math.max(0, i - 120), i);
        assertThat(before).doesNotContain("@Transactional");
        String event = read("application/internal/WorkflowEvent.java");
        assertThat(event).contains("UUID leadId").doesNotContain("Customer lead");
    }

    @Test
    void deletingACommunicationIsScopedToTheCustomerAndAudited() throws Exception {
        String s = read("application/internal/CustomerCommunicationService.java");
        assertThat(s).contains("customerId.equals(c.getCustomerId())").contains("AuditAction.DELETED");
        assertThat(read("api/CustomerCommunicationController.java")).contains("communicationService.delete(tenantId, customerId, id)");
    }
}

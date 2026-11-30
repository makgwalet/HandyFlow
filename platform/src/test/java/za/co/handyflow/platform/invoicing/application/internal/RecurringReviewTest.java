package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class RecurringReviewTest {
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + rel)); }

    @Test void onlyAFixedScheduleSetToReviewIsLeftAsADraft() {
        assertTrue(RecurringReviewRules.leaveAsDraft(true, false));
        assertFalse(RecurringReviewRules.leaveAsDraft(false, false));
        assertFalse(RecurringReviewRules.leaveAsDraft(true, true), "variable-hours contracts already wait for a person");
        assertFalse(RecurringReviewRules.leaveAsDraft(false, true));
    }

    @Test void theStaffMessageSaysNothingWasSent() {
        assertEquals("Recurring invoice ready to review: Gate rental", RecurringReviewRules.readyTitle("Gate rental"));
        String m = RecurringReviewRules.readyMessage("Gate rental", "FPS-INV-00042");
        assertTrue(m.contains("FPS-INV-00042") && m.contains("It has not been issued or sent."));
    }

    @Test void aDraftIsNotIssuedPostedOrEmailed() throws Exception {
        String s = read("invoicing/application/internal/InvoicingScheduler.java");
        int decide = s.indexOf("boolean draftForReview"), issue = s.indexOf("invoice.markIssued(dueDate)"), event = s.indexOf("InvoiceIssuedEvent.of", issue),
                mail = s.indexOf("mailer.send(tenantId, EmailOutboxService.DocRef.invoice(invoice.getId(), \"RECURRING\")");
        assertTrue(decide > 0 && decide < issue && issue < event && event < mail);
        assertTrue(s.substring(decide, issue).contains("if (!draftForReview) {"), "issue and ledger event only when not a draft");
        assertTrue(s.contains("if (!draftForReview) try {"), "email only when not a draft");
        assertTrue(s.contains("NotificationType.RECURRING_INVOICE_READY"));
    }

    @Test void theScheduleStillMovesOnWhenTheInvoiceIsADraft() throws Exception {
        String s = read("invoicing/application/internal/InvoicingScheduler.java");
        int draft = s.indexOf("boolean draftForReview"), ran = s.indexOf("schedule.markRan(Instant.now())"), ret = s.indexOf("if (draftForReview) {\n            staffNotifier");
        assertTrue(ran > draft && ran < ret, "markRan happens before the early return for a draft");
        assertTrue(s.indexOf("delayQueue.issued(delayed.id(), invoice.getId())") > draft, "a delayed occurrence is still closed against its invoice");
    }

    @Test void theFlagIsStoredCreatedAndChangedButNotRequiredToChange() throws Exception {
        String svc = read("invoicing/application/internal/RecurringScheduleService.java");
        assertTrue(svc.contains("schedule.changeReviewBeforeIssue(Boolean.TRUE.equals(req.reviewBeforeIssue()))"));
        assertTrue(svc.contains("if (req.reviewBeforeIssue() != null) schedule.changeReviewBeforeIssue(req.reviewBeforeIssue());"), "null leaves it as it is");
        assertTrue(svc.contains("s.isReviewBeforeIssue()"));
        assertTrue(read("invoicing/domain/model/RecurringSchedule.java").contains("@Column(name = \"review_before_issue\", nullable = false)"));
        assertTrue(read("notifications/domain/model/NotificationType.java").contains("RECURRING_INVOICE_READY(INFO, Set.of(IN_APP))"));
    }

    @Test void oldCallersOfTheRequestsStillCompile() throws Exception {
        assertTrue(read("invoicing/dto/CreateRecurringScheduleRequest.java").contains("public CreateRecurringScheduleRequest(UUID customerId"));
        assertTrue(read("invoicing/dto/UpdateRecurringScheduleRequest.java").contains("public UpdateRecurringScheduleRequest(String title"));
    }

    @Test void theMigrationAddsAnOffByDefaultColumn() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V996__recurring_review_before_issue.sql"));
        assertTrue(m.contains("review_before_issue BOOLEAN NOT NULL DEFAULT FALSE"));
    }
}

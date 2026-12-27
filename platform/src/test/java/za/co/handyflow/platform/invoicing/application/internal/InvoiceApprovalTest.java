package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceApprovalRules;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceApprovalRules.Action;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class InvoiceApprovalTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/" + rel)); }
    private static final UUID ANN = UUID.randomUUID(), BEN = UUID.randomUUID();

    @Test void belowTheLimitOrWithNoLimitTheInvoiceIsIssuedAsBefore() {
        assertEquals(Action.ISSUE, InvoiceApprovalRules.onIssue(null, d("999999.00"), null, null));
        assertEquals(Action.ISSUE, InvoiceApprovalRules.onIssue(d("10000.00"), d("9999.99"), null, null));
    }

    @Test void atOrAboveTheLimitApprovalIsAsked() {
        assertEquals(Action.REQUEST, InvoiceApprovalRules.onIssue(d("10000.00"), d("10000.00"), null, null));
        assertEquals(Action.REQUEST, InvoiceApprovalRules.onIssue(d("10000.00"), d("25000.00"), null, null));
    }

    @Test void aWaitingRequestIsNotAskedTwice() {
        assertEquals(Action.WAIT, InvoiceApprovalRules.onIssue(d("10000.00"), d("25000.00"), "PENDING", d("25000.00")));
    }

    @Test void anApprovalHoldsOnlyForTheTotalItWasGivenAt() {
        assertEquals(Action.ISSUE, InvoiceApprovalRules.onIssue(d("10000.00"), d("25000.00"), "APPROVED", d("25000.00")));
        assertEquals(Action.REQUEST, InvoiceApprovalRules.onIssue(d("10000.00"), d("26000.00"), "APPROVED", d("25000.00")), "changed after approval");
        assertEquals(Action.REQUEST, InvoiceApprovalRules.onIssue(d("10000.00"), d("26000.00"), "PENDING", d("25000.00")), "changed while waiting");
    }

    @Test void aRejectedInvoiceCanBeAskedAgain() {
        assertEquals(Action.REQUEST, InvoiceApprovalRules.onIssue(d("10000.00"), d("25000.00"), "REJECTED", d("25000.00")));
    }

    @Test void theLimitIsValidated() {
        assertNull(InvoiceApprovalRules.thresholdProblem(null));
        assertNull(InvoiceApprovalRules.thresholdProblem(d("5000")));
        assertNotNull(InvoiceApprovalRules.thresholdProblem(d("0")));
        assertNotNull(InvoiceApprovalRules.thresholdProblem(d("-1")));
        assertNotNull(InvoiceApprovalRules.thresholdProblem(d("10.555")));
        assertNotNull(InvoiceApprovalRules.thresholdProblem(d("1000000000")));
    }

    @Test void youCannotApproveYourOwnRequestWhenSomeoneElseCan() {
        assertNull(InvoiceApprovalRules.decisionProblem("PENDING", ANN, BEN, 1));
        assertNotNull(InvoiceApprovalRules.decisionProblem("PENDING", ANN, ANN, 1));
        assertNull(InvoiceApprovalRules.decisionProblem("PENDING", ANN, ANN, 0), "nobody else holds the permission");
        assertNotNull(InvoiceApprovalRules.decisionProblem("APPROVED", ANN, BEN, 1));
        assertNotNull(InvoiceApprovalRules.decisionProblem(null, ANN, BEN, 1));
    }

    @Test void aRejectionNeedsAReason() {
        assertNotNull(InvoiceApprovalRules.rejectionProblem(null));
        assertNotNull(InvoiceApprovalRules.rejectionProblem("no"));
        assertNull(InvoiceApprovalRules.rejectionProblem("Price is wrong"));
    }

    @Test void theWaitingMessageNamesTheLimit() {
        assertTrue(InvoiceApprovalRules.waitingMessage(d("10000")).contains("R 10,000.00"));
    }

    @Test void theIssueButtonGoesThroughApprovalAndApprovalIssuesInOneStep() throws Exception {
        String c = read("java/za/co/handyflow/platform/invoicing/api/InvoiceController.java");
        int a = c.indexOf("@PostMapping(\"/{id}/issue\")");
        assertTrue(c.substring(a, a + 400).contains("invoiceApprovalService.issue("));
        String s = read("java/za/co/handyflow/platform/invoicing/application/internal/InvoiceApprovalService.java");
        int mark = s.indexOf("SET status = 'APPROVED'"), issue = s.indexOf("invoiceService.issueInvoice(tenantId, invoiceId);", mark);
        assertTrue(mark > 0 && issue > mark, "the approval is saved and the invoice issued in the same transaction");
        assertTrue(s.contains("invoice.getStatus() == InvoiceStatus.DRAFT ? thresholdFor(tenantId, invoiceId) : null"), "only a draft is held back, by the limit of its branch");
        assertTrue(s.contains("INVOICE_CHANGED"));
    }

    @Test void endpointsNeedTheRightPermissions() throws Exception {
        String c = read("java/za/co/handyflow/platform/invoicing/api/InvoiceApprovalController.java");
        String[][] e = {{"@GetMapping(\"/settings/approval\")", "SETTINGS_MANAGE"}, {"@PutMapping(\"/settings/approval\")", "SETTINGS_MANAGE"},
                {"@GetMapping(\"/invoices/{id}/approval\")", "INVOICE_READ"}, {"@PostMapping(\"/invoices/{id}/approval/approve\")", "INVOICE_APPROVE"},
                {"@PostMapping(\"/invoices/{id}/approval/reject\")", "INVOICE_APPROVE"}};
        for (String[] x : e) { int a = c.indexOf(x[0]); assertTrue(a > 0 && c.substring(a, a + 140).contains(x[1]), x[0]); }
    }

    @Test void theMigrationAddsThePermissionAndKeepsOneRequestPerInvoice() throws Exception {
        String m = read("resources/db/migration/V1002__invoice_approval.sql");
        assertTrue(m.contains("PRIMARY KEY (tenant_id, invoice_id)") && m.contains("'INVOICE_APPROVE'") && m.contains("IN ('ADMIN', 'OWNER')"));
    }
}

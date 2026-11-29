package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source checks for the write-off wiring: the rules are used, the balance counts write-offs everywhere, nothing posts from invoicing. */
class WriteOffWiringTest {
    private static String read(String f) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + f)); }

    @Test void approvalGoesThroughTheRulesAndNeedsADifferentPerson() throws Exception {
        String s = read("invoicing/application/internal/WriteOffService.java");
        assertTrue(s.contains("WriteOffRules.approveProblem(w.getStatus(), w.getRequestedBy(), approver)"));
        assertTrue(s.contains("WriteOffRules.requestProblem(invoice.getStatus().name(), invoice.getBalanceDue(), req.amount(), req.reason(), pending)"));
        assertTrue(s.contains("WriteOffRules.relief(registeredOnIssue"));
    }

    @Test void theVatPartComesFromTheShareLeftAfterCreditNotes() throws Exception {
        String s = read("invoicing/application/internal/WriteOffService.java");
        assertTrue(s.contains("invoice.getTotal().subtract(creditedTotal), invoice.getVatTotal().subtract(creditedVat)"));
        assertTrue(s.contains("\"ISSUED\".equals(cn.getStatus())"));
    }

    @Test void reversalIsOnlyWhileTheVatPeriodIsOpen() throws Exception {
        String s = read("invoicing/application/internal/WriteOffService.java");
        assertTrue(s.contains("periodCheck.vatPeriodOpen(tenantId, w.getWrittenOffOn())"));
        assertTrue(s.contains("WriteOffRules.reverseProblem(w.getStatus(), open, w.getRecovered())"));
    }

    @Test void invoicingPublishesEventsAndNeverPostsToTheLedger() throws Exception {
        String s = read("invoicing/application/internal/WriteOffService.java");
        assertTrue(s.contains("new InvoiceWrittenOffEvent(") && s.contains("new InvoiceWriteOffReversedEvent(") && s.contains("new InvoiceWriteOffRecoveredEvent("));
        assertFalse(s.contains("za.co.handyflow.platform.accounting"));
    }

    @Test void everyBalanceCountsWhatWasWrittenOff() throws Exception {
        assertTrue(read("invoicing/domain/model/Invoice.java").contains("WriteOffRules.outstanding(total, amountPaid, creditedAmount, writtenOffAmount)"));
        String f = read("invoicing/application/internal/InvoicingFacadeImpl.java");
        assertEquals(2, f.split("getWrittenOffAmount\\(\\)", -1).length - 1);
        String c = read("accounting/application/internal/CashForecastService.java");
        assertTrue(c.contains("total - amount_paid - credited_amount - written_off_amount AS balance"));
        assertTrue(c.contains("total - amount_paid - credited_amount - written_off_amount > 0"));
    }

    @Test void controllerUsesTheTwoPersonPermissions() throws Exception {
        String s = read("invoicing/api/WriteOffController.java");
        assertTrue(s.contains("@PostMapping(\"/invoice/{invoiceId}\")\n    @PreAuthorize(\"hasAuthority('CREDIT_NOTE_ISSUE')\")"));
        assertTrue(s.contains("@PostMapping(\"/{id}/approve\")\n    @PreAuthorize(\"hasAuthority('CREDIT_NOTE_APPROVE')\")"));
        assertTrue(s.contains("hasAuthority('INVOICE_PAYMENT')"));
    }
}

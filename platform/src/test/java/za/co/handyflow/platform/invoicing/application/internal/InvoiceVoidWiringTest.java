package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Voiding an invoice is wired from the endpoint through the entity, the audit trail and the ledger. */
class InvoiceVoidWiringTest {

    private static final String M = "src/main/java/za/co/handyflow/platform/";
    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test void endpointNeedsTheApprovalPermission() throws IOException {
        String c = read(M + "invoicing/api/InvoiceVoidController.java");
        assertTrue(c.contains("@PostMapping(\"/{id}/void\")"));
        assertTrue(c.contains("hasAuthority('CREDIT_NOTE_APPROVE')"));
    }

    @Test void serviceChecksRulesAuditsAndOnlyPublishesForIssuedInvoices() throws IOException {
        String s = read(M + "invoicing/application/internal/InvoiceVoidService.java");
        assertTrue(s.contains("VoidRules.cleanReason(rawReason)"));
        assertTrue(s.contains("VoidRules.problem("));
        assertTrue(s.contains("\"INVOICE_VOIDED\""));
        assertTrue(s.contains("if (VoidRules.needsLedgerReversal(status))"));
        assertTrue(s.contains("new InvoiceVoidedEvent("));
    }

    @Test void entityMovesToCancelledAndRemembersWhoAndWhy() throws IOException {
        String e = read(M + "invoicing/domain/model/Invoice.java");
        int i = e.indexOf("public void voidInvoice(");
        String body = e.substring(i, e.indexOf("}", e.indexOf("this.updatedAt", i)));
        assertTrue(body.contains("InvoiceStatus.CANCELLED") && body.contains("this.voidedBy = by") && body.contains("this.voidReason = reason"));
        String m = read("src/main/resources/db/migration/V987__invoice_void.sql");
        assertTrue(m.contains("voided_at") && m.contains("voided_by") && m.contains("void_reason"));
    }

    @Test void accountingMirrorsTheIssueJournalUnderItsOwnKey() throws IOException {
        String h = read(M + "accounting/application/internal/InvoiceVoidAccountingHandler.java");
        assertTrue(h.contains("@ApplicationModuleListener"));
        assertTrue(h.contains("PostingKeys.of(\"invoicing\", \"invoice-voided\", e.invoiceId())"));
        assertTrue(h.contains("PostingKeys.of(\"invoicing\", \"invoice-issued\", e.invoiceId())"));
        assertTrue(h.contains("VoidMirrorRules.mirror("));
        assertTrue(h.contains("postOnceOrRecord("));
        assertTrue(h.contains("recordFailure("));
    }

    @Test void theInvoicePdfMarksAVoidedInvoice() throws IOException {
        assertTrue(read(M + "invoicing/application/internal/InvoiceDocumentModel.java").contains("\"VOID INVOICE\""));
    }
}

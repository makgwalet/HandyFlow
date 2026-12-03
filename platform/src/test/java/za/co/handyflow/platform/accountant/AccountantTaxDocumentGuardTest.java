package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Reads the controller, service and migration (no database) and checks the promises about tax invoices. */
class AccountantTaxDocumentGuardTest {
    private static final String BASE = "src/main/java/za/co/handyflow/platform/accountant/";
    private static final Path CONTROLLER = Path.of(BASE + "api/AccountantTaxDocumentController.java");
    private static final Path SERVICE = Path.of(BASE + "application/internal/TaxDocumentService.java");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1089__accountant_tax_invoices.sql");

    @Test void issuingAndConfiguringNeedTheirOwnPartnerPermissions() throws IOException {
        String c = Files.readString(CONTROLLER);
        assertEquals(2, count(c, "hasAuthority('ACCOUNTANT_TAX_INVOICE_ISSUE')"));
        assertEquals(1, count(c, "hasAuthority('ACCOUNTANT_BILLING_CONFIG')"));
        assertFalse(c.contains("ACCOUNTANT_WRITE"), "the broad write permission must not reach tax invoices");
        assertEquals(2, count(c, "hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')"), "billing settings and the client's documents are readable with finance read");
    }

    @Test void everyIssuePathChecksTheGateAndTheClientAccess() throws IOException {
        String s = Files.readString(SERVICE);
        assertEquals(2, count(s, "requireOpen(tenantId, today);"), "invoice and credit note both check the gate first");
        assertTrue(s.contains("access.require(tenantId, clientId)"));
        assertTrue(s.contains("access.require(tenantId, inv.clientId())"));
        assertTrue(s.contains("rules.approvedAndInForce(tenantId, \"VAT_INVOICE\""), "needs an approved VAT_INVOICE rule set");
    }

    @Test void issuedDocumentsCannotBeChanged() throws IOException {
        String sql = Files.readString(MIGRATION);
        assertTrue(sql.contains("BEFORE UPDATE OR DELETE ON acc_tax_documents"));
        assertTrue(sql.contains("BEFORE UPDATE OR DELETE ON acc_tax_document_lines"));
        assertTrue(sql.contains("tax_invoices_enabled BOOLEAN NOT NULL DEFAULT false"), "off by default");
        assertTrue(sql.contains("vat_registered       BOOLEAN NOT NULL DEFAULT false"), "nobody is assumed to be VAT registered");
        assertTrue(sql.contains("uq_acc_tax_documents_fee_note"), "one tax invoice per fee note");
        assertTrue(sql.contains("p.name = 'ACCOUNTANT_SIGNOFF'"), "partner-only like V1084");
        assertFalse(Files.readString(SERVICE).contains("UPDATE acc_tax_documents"));
        assertFalse(Files.readString(SERVICE).contains("DELETE FROM acc_tax_document"));
    }

    @Test void taxInvoicesDoNotPostToTheLedgerAgain() throws IOException {
        String s = Files.readString(SERVICE);
        assertFalse(s.contains("postFeeNoteRevenue") || s.contains("AccountingFacade") || s.contains("LedgerPostingService"));
    }

    private static int count(String s, String needle) { int n = 0, i = 0; while ((i = s.indexOf(needle, i)) >= 0) { n++; i += needle.length(); } return n; }
}

package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.TaxDocumentRules.Issue;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class WalkinAddressTest {

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static InvoiceFacts walkin(String address) {
        return new InvoiceFacts(null, "INV-1", InvoiceStatus.DRAFT, "Job", null, d("100"), d("15"), d("115"), d("0"), d("0"), d("0"), d("115"),
                "Wendy Dlamini", "wendy@example.com", "082 555 0100", List.of(), null, address);
    }

    @Test void aWalkinsAddressIsPrintedBeforeTheirContactDetails() {
        var party = InvoiceDocumentModel.customer(walkin("12 Main Road\nSandton\r\n2196"), null);
        assertEquals("Wendy Dlamini", party.name());
        assertEquals(List.of("12 Main Road", "Sandton", "2196", "wendy@example.com", "082 555 0100"), party.lines());
    }

    @Test void aWalkinWithNoAddressPrintsAsBefore() {
        assertEquals(List.of("wendy@example.com", "082 555 0100"), InvoiceDocumentModel.customer(walkin(null), null).lines());
        assertEquals(List.of("wendy@example.com", "082 555 0100"), InvoiceDocumentModel.customer(walkin("  \n "), null).lines());
    }

    @Test void theOldFactsConstructorsStillWork() {
        var f = new InvoiceFacts(null, "INV-1", InvoiceStatus.DRAFT, "Job", null, d("1"), d("0"), d("1"), d("0"), d("0"), d("0"), d("1"), null, null, null, List.of());
        assertNull(f.customerReference());
        assertNull(f.walkinAddress());
        var g = new InvoiceFacts(null, "INV-1", InvoiceStatus.DRAFT, "Job", null, d("1"), d("0"), d("1"), d("0"), d("0"), d("0"), d("1"), null, null, null, List.of(), "PO 1");
        assertEquals("PO 1", g.customerReference());
        assertNull(g.walkinAddress());
    }

    @Test void aWalkinsAddressSatisfiesTheFullInvoiceCheck() {
        var none = TaxDocumentRules.recipientIssues(d("6000"), "Wendy", null, null);
        assertTrue(none.stream().anyMatch(i -> i.message().contains("address")));
        var with = TaxDocumentRules.recipientIssues(d("6000"), "Wendy", Map.of("street", "12 Main Road\nSandton"), null);
        assertTrue(with.stream().noneMatch(i -> "ERROR".equals(i.severity())), with.toString());
    }

    // ---- issue is blocked for a vendor's incomplete tax invoice ----

    private static final Issue NAME = new Issue("ERROR", "The business name is not set.");
    private static final Issue ADDR = new Issue("ERROR", "An invoice above R 5,000 must show the customer's address.");
    private static final Issue WARN = new Issue("WARNING", "No VAT number.");
    private static final Issue INFO = new Issue("INFO", "If the customer is a VAT vendor...");

    @Test void aVendorCannotIssueAnInvoiceWithErrors() {
        String p = TaxDocumentRules.issueProblem(true, List.of(WARN, ADDR, INFO));
        assertNotNull(p);
        assertTrue(p.startsWith("This tax invoice cannot be issued yet."));
        assertTrue(p.contains("customer's address"));
        assertFalse(p.contains("No VAT number"), "only errors are listed");
        String two = TaxDocumentRules.issueProblem(true, List.of(NAME, ADDR));
        assertTrue(two.contains("business name") && two.contains("customer's address"));
    }

    @Test void warningsNotesAndNonVendorsNeverBlock() {
        assertNull(TaxDocumentRules.issueProblem(true, List.of(WARN, INFO)));
        assertNull(TaxDocumentRules.issueProblem(true, List.of()));
        assertNull(TaxDocumentRules.issueProblem(true, null));
        assertNull(TaxDocumentRules.issueProblem(false, List.of(NAME, ADDR)), "a business that is not a VAT vendor is not held to the tax-invoice rules");
    }

    // ---- wiring ----

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/invoicing");
    private static String read(String f) throws IOException { return Files.readString(MAIN.resolve(f)); }

    @Test void manualIssueChecksTheInvoiceBeforeAnythingIsSavedOrPosted() throws IOException {
        String s = read("application/internal/InvoiceService.java");
        int issue = s.indexOf("public InvoiceResponse issueInvoice(");
        int check = s.indexOf("taxCheck.issueProblem(tenantId, id)", issue);
        int save = s.indexOf("invoice.markIssued(dueDate)", issue);
        assertTrue(check > issue && check < save);
        assertTrue(s.contains("\"TAX_DOCUMENT_INCOMPLETE\""));
        assertTrue(s.contains("private TaxDocumentCheckService taxCheck;"));
    }

    @Test void theWalkinAddressIsSavedLoadedAndShownEverywhereTheInvoiceGoes() throws IOException {
        assertTrue(read("application/internal/InvoiceComposeService.java").contains("invoice.setWalkinClientAddress(req.walkinClientAddress())"));
        assertTrue(read("application/internal/InvoiceQueryService.java").contains("inv.getWalkinClientAddress()"));
        assertTrue(read("application/internal/InvoicePdfService.java").contains("i.getWalkinClientAddress()"));
        assertTrue(read("application/internal/TaxDocumentCheckService.java").contains("invoice.getWalkinClientAddress()"));
        assertTrue(read("dto/InvoiceDocumentRequest.java").contains("String walkinClientAddress"));
        assertTrue(read("dto/InvoiceResponse.java").contains("String walkinClientAddress"));
        String e = read("domain/model/Invoice.java");
        assertTrue(e.contains("@Column(name = \"walkin_client_address\", length = 500)"));
        assertTrue(e.substring(e.indexOf("public void setWalkinClientAddress(")).contains("Only a draft invoice can be edited"));
        assertTrue(Files.readString(Path.of("src/main/resources/db/migration/V991__invoice_walkin_address.sql")).contains("walkin_client_address VARCHAR(500)"));
    }
}

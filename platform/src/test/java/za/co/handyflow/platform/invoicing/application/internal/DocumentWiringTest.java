package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks that the document engine fixes (audit section 4) stay wired in. Run from the platform folder. */
class DocumentWiringTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/invoicing");

    private static String read(String relative) throws IOException { return Files.readString(ROOT.resolve(relative)); }

    private static String method(String source, String signature, String endMarker) {
        int start = source.indexOf(signature);
        assertTrue(start >= 0, "missing " + signature);
        int end = source.indexOf(endMarker, start + signature.length());
        assertTrue(end > start, "no end for " + signature);
        return source.substring(start, end);
    }

    @Test void theCompanysVatStatusDecidesTheRateOnEveryPathThatStoresALine() throws IOException {
        String policy = read("application/internal/DocumentVatPolicy.java");
        assertTrue(policy.contains("vatSettings.treatment(tenantId, calendar.today(tenantId))"), "today in the company's own zone");
        assertTrue(policy.contains("DocumentRules.lineRate(treatment.registered()"));
        String quotes = read("application/internal/QuoteService.java");
        assertTrue(method(quotes, "public QuoteResponse addLineItem(", "QuoteLineItem.create(").contains("vatPolicy.rateFor(tenantId, request)"));
        String invoices = read("application/internal/InvoiceService.java");
        assertTrue(invoices.contains("retainerVatRate(tenantId, req),"), "the retainer line no longer takes the client's rate as is");
        assertFalse(method(invoices, "public InvoiceResponse createRetainer(", "invoice.addLineItem(li)").contains("req.vatRate(),"));
        assertTrue(read("application/internal/QuoteComposeService.java").contains("vatPolicy.rateFor(tenantId, l)"));
        assertTrue(read("application/internal/InvoiceComposeService.java").contains("vatPolicy.rateFor(tenantId, l)"));
    }

    @Test void quotesAndInvoicesAreSavedWithTheirLinesInOneTransaction() throws IOException {
        for (String f : new String[] {"QuoteComposeService", "InvoiceComposeService"}) {
            String src = read("application/internal/" + f + ".java");
            assertTrue(src.contains("@Transactional\n    public"), f + " create/update must be transactional");
            assertTrue(src.contains("check(tenantId, req);"), f + " validates before saving");
        }
        String quotes = read("application/internal/QuoteComposeService.java");
        assertTrue(quotes.contains("blankToNull(req.notes())"), "the quote's notes are saved");
        assertTrue(method(quotes, "public QuoteResponse update(", "private void check").contains("DocumentRules.editProblem"));
        String inv = read("application/internal/InvoiceComposeService.java");
        assertTrue(method(inv, "public InvoiceResponse update(", "public InvoiceSentResponse send").contains("DocumentRules.editProblem"));
    }

    @Test void emailingAnInvoiceReportsAFailureInsteadOfSwallowingIt() throws IOException {
        String inv = read("application/internal/InvoiceComposeService.java");
        String send = method(inv, "public InvoiceSentResponse send(", "private void check");
        assertTrue(send.contains("mailer.sendNow("), "the synchronous sender throws, so a failure is reported");
        assertFalse(send.contains("sendWithAttachment"), "the async sender swallows failures");
        assertTrue(send.contains("DocumentRules.sendProblem"));
        assertTrue(send.contains("\"EMAIL_FAILED\""));
        assertFalse(inv.contains("@Transactional\n    public InvoiceSentResponse"), "no database transaction held open while mail is sent");
    }

    @Test void theEntitiesRefuseToEditAnythingButADraft() throws IOException {
        assertTrue(method(read("domain/model/Quote.java"), "public void editDraft(", "this.customerId").contains("QuoteStatus.DRAFT"));
        assertTrue(method(read("domain/model/Invoice.java"), "public void editDraft(", "this.customerId").contains("InvoiceStatus.DRAFT"));
    }

    @Test void theControllersExposeTheNewEndpointsWithTheRightAuthorities() throws IOException {
        String invoices = read("api/InvoiceController.java");
        assertTrue(method(invoices, "@PostMapping\n", "createInvoice(").contains("INVOICE_CREATE"));
        assertTrue(method(invoices, "@PutMapping(\"/{id}\")", "updateDraft(").contains("INVOICE_CREATE"));
        assertTrue(method(invoices, "@PostMapping(\"/{id}/send\")", "sendInvoice(").contains("INVOICE_SEND"));
        String quotes = read("api/QuoteController.java");
        assertTrue(method(quotes, "@PutMapping(\"/{id}\")", "updateDraft(").contains("INVOICE_CREATE"));
        assertTrue(method(quotes, "public ResponseEntity<ApiResponse<QuoteResponse>> createQuote(", "return ResponseEntity.status").contains("quoteComposeService.create("));
    }
}

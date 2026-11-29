package za.co.handyflow.platform.accounting;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source checks: a credit note mirrors the posted invoice journal and is blocked, not guessed, when there is none. */
class CreditMirrorWiringTest {
    private static String handler() throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/accounting/application/internal/InvoicingAccountingEventHandler.java"));
    }

    @Test void theCreditNoteReadsTheJournalTheInvoiceWasPostedWith() throws Exception {
        String s = handler();
        int credit = s.indexOf("void onCreditNoteIssued");
        String body = s.substring(credit);
        assertTrue(body.contains("journalRepo.findLiveBySourceKey(event.tenantId(), issueKey)"));
        assertTrue(body.contains("PostingKeys.of(\"invoicing\", \"invoice-issued\", event.invoiceId())"));
        assertTrue(body.contains("CreditMirrorRules.mirror("));
    }

    @Test void aMissingOrUnreadableOriginalGoesToPostingProblemsAndNothingIsPosted() throws Exception {
        String body = handler().substring(handler().indexOf("void onCreditNoteIssued"));
        int missing = body.indexOf("if (original == null)");
        int firstPost = body.indexOf("ledgerPosting.postOnceOrRecord");
        assertTrue(missing > 0 && missing < firstPost);
        String block = body.substring(missing, firstPost);
        assertTrue(block.contains("ledgerPosting.recordFailure"));
        assertTrue(block.contains("return;"));
        assertTrue(block.contains("if (!mirrored.ok())"));
    }

    @Test void theCreditNoteServiceTakesItsVatRateFromTheInvoice() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/application/internal/CreditNoteService.java"));
        assertTrue(s.contains("CreditNoteVatRules.rate(req.vatRate(), invoice.getSubtotal(), invoice.getVatTotal()"));
        assertFalse(s.contains("req.vatRate() != null ? req.vatRate() : vatRateProvider.ratePercent()"));
    }
}

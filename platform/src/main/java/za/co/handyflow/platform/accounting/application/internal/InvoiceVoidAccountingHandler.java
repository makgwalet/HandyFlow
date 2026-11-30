package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.domain.repository.AccJournalEntryRepository;
import za.co.handyflow.platform.accounting.domain.rules.VoidMirrorRules;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.invoicing.InvoiceVoidedEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * A voided invoice's issue journal is undone by its exact mirror (source key {@code invoice-voided:{invoiceId}}), so the
 * revenue, VAT and receivable the invoice posted all go back, whatever repairs have changed on the invoice since. Nothing is
 * guessed: with no readable original the void waits in Posting problems until the invoice is repaired.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class InvoiceVoidAccountingHandler {

    private final AccJournalEntryRepository journalRepo;
    private final LedgerPostingService ledgerPosting;

    @ApplicationModuleListener
    void onInvoiceVoided(InvoiceVoidedEvent e) {
        String key = PostingKeys.of("invoicing", "invoice-voided", e.invoiceId());
        String summary = "Invoice voided: " + e.invoiceNumber();
        try {
            String issueKey = PostingKeys.of("invoicing", "invoice-issued", e.invoiceId());
            var original = journalRepo.findLiveBySourceKey(e.tenantId(), issueKey).orElse(null);
            if (original == null) {
                ledgerPosting.recordFailure(e.tenantId(), key, summary,
                        "Invoice " + e.invoiceNumber() + " has no posting in the ledger to reverse. Repair the invoice under Invoice ledger repair, then post this void again");
                return;
            }
            var mirrored = VoidMirrorRules.mirror(original.getLines().stream()
                    .map(l -> new VoidMirrorRules.Posted(l.getAccountId(), l.getDebitAmount(), l.getCreditAmount())).toList());
            if (!mirrored.ok()) {
                ledgerPosting.recordFailure(e.tenantId(), key, summary, "Invoice " + e.invoiceNumber() + " cannot be voided in the ledger: " + mirrored.problem());
                return;
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            for (var p : mirrored.lines()) {
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(p.accountId(), "Invoice voided — " + e.invoiceNumber(), p.debit(), p.credit()));
            }
            ledgerPosting.postOnceOrRecord(e.tenantId(), key, new CreateJournalEntryRequest(
                    e.voidedOn(), summary, e.invoiceNumber(), "INVOICE", lines));
            log.info("[Accounting] Posted void journal for invoice={} tenant={}", e.invoiceNumber(), e.tenantId());
        } catch (Exception ex) {
            ledgerPosting.recordUnexpectedFailure(e.tenantId(), key, summary, ex);
            log.error("[Accounting] Failed to post void journal for invoice={} tenant={}: {}", e.invoiceNumber(), e.tenantId(), ex.getMessage(), ex);
        }
    }
}

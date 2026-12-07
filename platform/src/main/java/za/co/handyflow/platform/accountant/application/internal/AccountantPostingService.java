package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.accountant.domain.model.FeeNote;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Posts a practice's fee notes and payments to the ledger. The fee note and the payment are never undone by a posting
 * problem, so every way a posting can fail to happen is put in Accounting's posting-problems queue where someone will
 * see it: a missing account in the chart (nothing could be built), a payment with no bank account, and any unexpected
 * error. Before, those cases only wrote a log line, so a fee note looked complete with nothing in the ledger.
 * <p>
 * One key per business event: the fee note's id, and the payment's id (a second click on Record creates a second
 * payment, which is a second event).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountantPostingService {

    public static final String AR_ACCOUNT_CODE = "1100";
    public static final String REVENUE_ACCOUNT_CODE = "4000";
    public static final String VAT_ACCOUNT_CODE = "2100";

    private final AccountingFacade accountingFacade;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;

    public static String feeNoteKey(UUID feeNoteId) {
        return PostingStatusRules.feeNoteKey(feeNoteId);
    }

    public static String paymentKey(UUID paymentId) {
        return PostingStatusRules.paymentKey(paymentId);
    }

    /** Debit receivables, credit revenue and VAT output. */
    public void postFeeNoteRevenue(TenantId tenantId, FeeNote feeNote, BigDecimal subtotal, BigDecimal vatAmount) {
        if (seams != null && seams.skip(tenantId, "accounting", "accountant:fee-note")) return;
        String key = feeNoteKey(feeNote.getId());
        String summary = "Accountant fee note " + feeNote.getInvoiceNumber();
        try {
            UUID ar = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            UUID revenue = findAccountByCode(tenantId, REVENUE_ACCOUNT_CODE);
            if (ar == null || revenue == null) {
                skipped(tenantId, key, summary, "The chart of accounts has no account " + (ar == null ? AR_ACCOUNT_CODE + " (receivables)" : REVENUE_ACCOUNT_CODE + " (fee revenue)")
                        + ", so fee note " + feeNote.getInvoiceNumber() + " was not posted to the ledger");
                return;
            }
            boolean hasVat = vatAmount != null && vatAmount.compareTo(BigDecimal.ZERO) > 0;
            UUID vat = null;
            if (hasVat) {
                vat = findAccountByCode(tenantId, VAT_ACCOUNT_CODE);
                if (vat == null) {
                    skipped(tenantId, key, summary, "The chart of accounts has no account " + VAT_ACCOUNT_CODE
                            + " (VAT output), so fee note " + feeNote.getInvoiceNumber() + " was not posted to the ledger");
                    return;
                }
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    ar, "Accountant fee — " + feeNote.getInvoiceNumber(), feeNote.getTotal(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    revenue, "Fee revenue — " + feeNote.getInvoiceNumber(), null, subtotal));
            if (hasVat) {
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                        vat, "VAT output — " + feeNote.getInvoiceNumber(), null, vatAmount));
            }
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Accountant fee note: " + feeNote.getInvoiceNumber(),
                    feeNote.getInvoiceNumber(), "MANUAL", lines);
            accountingFacade.postOnceOrRecord(tenantId, key, req);
            log.info("Posted revenue journal for fee note={} tenant={}", feeNote.getInvoiceNumber(), tenantId);
        } catch (Exception e) {
            accountingFacade.recordUnexpectedPostingFailure(tenantId, key, summary, e);
            log.error("Failed to post revenue journal for feeNote={} tenant={}: {}",
                    feeNote.getId(), tenantId, e.getMessage(), e);
        }
    }

    /** Debit the bank account that received the money, credit receivables. */
    public void postPayment(TenantId tenantId, FeeNote feeNote, UUID paymentId, BigDecimal amount, UUID bankAccountId) {
        if (seams != null && seams.skip(tenantId, "accounting", "accountant:payment")) return;
        String key = paymentKey(paymentId);
        String summary = "Accountant payment received " + feeNote.getInvoiceNumber();
        try {
            if (bankAccountId == null) {
                skipped(tenantId, key, summary, "No bank account was chosen for the payment on fee note "
                        + feeNote.getInvoiceNumber() + ", so it was not posted to the ledger");
                return;
            }
            java.util.Optional<UUID> bankGl = accountingFacade.resolveBankAccountGL(tenantId, bankAccountId);
            if (bankGl.isEmpty()) {
                skipped(tenantId, key, summary, "The bank account chosen for the payment on fee note "
                        + feeNote.getInvoiceNumber() + " is not linked to a ledger account, so it was not posted");
                return;
            }
            UUID ar = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            if (ar == null) {
                skipped(tenantId, key, summary, "The chart of accounts has no account " + AR_ACCOUNT_CODE
                        + " (receivables), so the payment on fee note " + feeNote.getInvoiceNumber() + " was not posted");
                return;
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = List.of(
                    new CreateJournalEntryRequest.JournalLineRequest(
                            bankGl.get(), "Payment received — " + feeNote.getInvoiceNumber(), amount, null),
                    new CreateJournalEntryRequest.JournalLineRequest(
                            ar, "Payment received — " + feeNote.getInvoiceNumber(), null, amount));
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Payment received: " + feeNote.getInvoiceNumber(),
                    feeNote.getInvoiceNumber(), "PAYMENT", lines);
            accountingFacade.postOnceOrRecord(tenantId, key, req);
            log.info("Posted payment journal for feeNote={} tenant={}", feeNote.getInvoiceNumber(), tenantId);
        } catch (Exception e) {
            accountingFacade.recordUnexpectedPostingFailure(tenantId, key, summary, e);
            log.error("Failed to post payment journal for feeNote={} tenant={}: {}",
                    feeNote.getId(), tenantId, e.getMessage(), e);
        }
    }

    private void skipped(TenantId tenantId, String key, String summary, String reason) {
        accountingFacade.recordPostingFailure(tenantId, key, summary, reason);
        log.warn("Not posted: {} tenant={} key={}", reason, tenantId, key);
    }

    private UUID findAccountByCode(TenantId tenantId, String code) {
        return accountingFacade.getAccounts(tenantId).stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(a -> a.id())
                .findFirst()
                .orElse(null);
    }
}

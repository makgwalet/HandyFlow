package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCreditNote;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCreditNoteRules;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInvoice;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCreditNoteRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInvoiceRepository;
import za.co.handyflow.platform.recruitmentagency.dto.CreditNoteResponse;
import za.co.handyflow.platform.recruitmentagency.dto.IssueCreditNoteRequest;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Credit notes against placement-fee invoices, typically after a guarantee failure. Issuing one reduces what the client owes, clears the
 * "credit note needed" flag, and posts the reverse of the invoice to the ledger.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyCreditNoteService {

    private static final String AR_ACCOUNT_CODE = "1100";
    private static final String REVENUE_ACCOUNT_CODE = "4000";
    private static final String VAT_ACCOUNT_CODE = "2100";

    private final RecAgencyInvoiceRepository invoiceRepo;
    private final RecAgencyCreditNoteRepository creditNoteRepo;
    private final TenantSequenceService sequenceService;
    private final AccountingFacade accountingFacade;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;

    @Transactional(readOnly = true)
    public List<CreditNoteResponse> list(TenantId tenantId, UUID invoiceId) {
        invoiceRepo.findByTenantAndId(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyInvoice", invoiceId.toString()));
        return creditNoteRepo.findForInvoice(tenantId.getValue(), invoiceId).stream().map(this::toResponse).toList();
    }

    @Transactional
    public CreditNoteResponse issue(TenantId tenantId, UUID invoiceId, IssueCreditNoteRequest req, UUID userId, String userName) {
        // Locked so two people crediting the same invoice together are handled one after the other.
        RecAgencyInvoice invoice = invoiceRepo.findByTenantAndIdForUpdate(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyInvoice", invoiceId.toString()));
        BigDecimal amount = req.amount().setScale(2, RoundingMode.HALF_UP);
        String reason = req.reason() == null ? null : req.reason().trim();
        RecAgencyCreditNoteRules.check(invoice.getTotal(), invoice.getCreditedAmount(), amount, reason);

        BigDecimal vat = RecAgencyCreditNoteRules.vatPortion(amount, invoice.getVatAmount(), invoice.getTotal());
        String number = "RCN" + String.format("%05d", sequenceService.nextValue(tenantId, "RECRUITMENTAGENCY_CREDITNOTE"));
        RecAgencyCreditNote note = RecAgencyCreditNote.issue(tenantId.getValue(), invoiceId, invoice.getPlacementId(), number, reason,
                amount, vat, userId, userName);
        creditNoteRepo.save(note);

        invoice.applyCredit(amount);
        invoiceRepo.save(invoice);

        postCreditJournal(tenantId, invoice, note);
        log.info("Credit note {} issued against invoice={} amount={} tenant={}", number, invoice.getInvoiceNumber(), amount, tenantId.getValue());
        return toResponse(note);
    }

    /** The reverse of the invoice: revenue and VAT down, what the client owes down. A failure is queued in Accounting, not lost. */
    private void postCreditJournal(TenantId tenantId, RecAgencyInvoice invoice, RecAgencyCreditNote note) {
        if (seams != null && seams.skip(tenantId, "accounting", "recruitmentagency:credit-note")) return;
        try {
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(tenantId, REVENUE_ACCOUNT_CODE);
            if (arAccountId == null || revenueAccountId == null) {
                queueUnposted(tenantId, note, "The chart of accounts has no account " + AR_ACCOUNT_CODE + " (receivables) or " + REVENUE_ACCOUNT_CODE + " (revenue)");
                return;
            }
            boolean hasVat = note.getVatAmount().signum() > 0;
            UUID vatAccountId = hasVat ? findAccountByCode(tenantId, VAT_ACCOUNT_CODE) : null;
            if (hasVat && vatAccountId == null) {
                queueUnposted(tenantId, note, "The chart of accounts has no VAT output account " + VAT_ACCOUNT_CODE);
                return;
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    revenueAccountId, "Placement fee credited: " + note.getCreditNoteNumber(), note.getSubtotal(), null));
            if (hasVat) {
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                        vatAccountId, "VAT output reversed: " + note.getCreditNoteNumber(), note.getVatAmount(), null));
            }
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    arAccountId, "Credit note against " + invoice.getInvoiceNumber(), null, note.getTotal()));
            CreateJournalEntryRequest journal = new CreateJournalEntryRequest(LocalDate.now(),
                    "Recruitment agency credit note: " + note.getCreditNoteNumber(), note.getCreditNoteNumber(), "MANUAL", lines);
            accountingFacade.postOnceOrRecord(tenantId, PostingKeys.of("recruitmentagency", "credit-note", note.getId()), journal);
        } catch (Exception e) {
            log.error("Failed to post credit note journal note={} tenant={}: {}", note.getId(), tenantId, e.getMessage(), e);
        }
    }

    /** A posting that could not be built goes to Accounting's posting-problems queue, where it is seen and can be retried. */
    private void queueUnposted(TenantId tenantId, RecAgencyCreditNote note, String reason) {
        log.warn("Credit note {} not posted for tenant={}: {}", note.getCreditNoteNumber(), tenantId, reason);
        accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("recruitmentagency", "credit-note", note.getId()),
                "Recruitment agency credit note " + note.getCreditNoteNumber(), reason);
    }

    private UUID findAccountByCode(TenantId tenantId, String code) {
        return accountingFacade.getAccounts(tenantId).stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(a -> a.id())
                .findFirst().orElse(null);
    }

    private CreditNoteResponse toResponse(RecAgencyCreditNote c) {
        return new CreditNoteResponse(c.getId(), c.getInvoiceId(), c.getCreditNoteNumber(), c.getReason(),
                c.getSubtotal(), c.getVatAmount(), c.getTotal(), c.getIssuedByName(), c.getIssuedAt());
    }
}

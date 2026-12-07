package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInvoice;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRefund;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRefundRules;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInvoiceRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyRefundRepository;
import za.co.handyflow.platform.recruitmentagency.dto.RefundDtos.RecordRefundRequest;
import za.co.handyflow.platform.recruitmentagency.dto.RefundDtos.RefundResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Paying a client back after a paid invoice was credited. A credit note on a paid invoice leaves the client with credit; this records
 * the money actually leaving, brings "refund due" down, and posts it to the ledger (receivables up, bank down).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyRefundService {

    private static final String AR_ACCOUNT_CODE = "1100";
    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");

    private final RecAgencyInvoiceRepository invoiceRepo;
    private final RecAgencyRefundRepository refundRepo;
    private final AccountingFacade accountingFacade;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;

    @Transactional(readOnly = true)
    public List<RefundResponse> list(TenantId tenantId, UUID invoiceId) {
        invoiceRepo.findByTenantAndId(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyInvoice", invoiceId.toString()));
        return refundRepo.findForInvoice(tenantId.getValue(), invoiceId).stream().map(this::toResponse).toList();
    }

    @Transactional
    public RefundResponse record(TenantId tenantId, UUID invoiceId, RecordRefundRequest req, UUID userId, String userName) {
        // Locked so two people refunding the same invoice together are handled one after the other, and the second sees the first.
        RecAgencyInvoice invoice = invoiceRepo.findByTenantAndIdForUpdate(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyInvoice", invoiceId.toString()));
        var amount = req.amount().setScale(2, RoundingMode.HALF_UP);
        RecAgencyRefundRules.check(invoice.refundDue(), amount, req.method(), req.refundedOn(), LocalDate.now(ZONE));

        RecAgencyRefund refund = RecAgencyRefund.record(tenantId.getValue(), invoiceId, amount, req.refundedOn(), req.method(),
                req.reference() == null || req.reference().isBlank() ? null : req.reference().trim(), req.bankAccountId(), userId, userName);
        refundRepo.save(refund);
        invoice.applyRefund(amount);
        invoiceRepo.save(invoice);

        postRefundJournal(tenantId, invoice, refund);
        log.info("Refund recorded invoice={} amount={} tenant={}", invoice.getInvoiceNumber(), amount, tenantId.getValue());
        return toResponse(refund);
    }

    /** Receivables up (the client's credit is used up), bank down. A posting that cannot be built is queued in Accounting, not lost. */
    private void postRefundJournal(TenantId tenantId, RecAgencyInvoice invoice, RecAgencyRefund refund) {
        if (seams != null && seams.skip(tenantId, "accounting", "recruitmentagency:refund")) return;
        String key = PostingKeys.of("recruitmentagency", "refund-paid", refund.getId());
        String summary = "Refund on recruitment agency invoice " + invoice.getInvoiceNumber();
        try {
            if (refund.getBankAccountId() == null) {
                queue(tenantId, key, summary, "No bank account was chosen, so the ledger does not know where the money was paid from");
                return;
            }
            Optional<UUID> bankGl = accountingFacade.resolveBankAccountGL(tenantId, refund.getBankAccountId());
            if (bankGl.isEmpty()) {
                queue(tenantId, key, summary, "The chosen bank account is not linked to a ledger account");
                return;
            }
            UUID ar = accountingFacade.getAccounts(tenantId).stream().filter(a -> AR_ACCOUNT_CODE.equals(a.accountCode()))
                    .map(a -> a.id()).findFirst().orElse(null);
            if (ar == null) {
                queue(tenantId, key, summary, "The chart of accounts has no receivables account " + AR_ACCOUNT_CODE);
                return;
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = List.of(
                    new CreateJournalEntryRequest.JournalLineRequest(ar, "Refund to client: " + invoice.getInvoiceNumber(), refund.getAmount(), null),
                    new CreateJournalEntryRequest.JournalLineRequest(bankGl.get(), "Refund paid: " + invoice.getInvoiceNumber(), null, refund.getAmount()));
            accountingFacade.postOnceOrRecord(tenantId, key, new CreateJournalEntryRequest(refund.getRefundedOn(),
                    "Recruitment agency refund: " + invoice.getInvoiceNumber(), invoice.getInvoiceNumber(), "PAYMENT", lines));
        } catch (Exception e) {
            log.error("Failed to post refund journal refund={} tenant={}: {}", refund.getId(), tenantId, e.getMessage(), e);
        }
    }

    private void queue(TenantId tenantId, String key, String summary, String reason) {
        log.warn("{} not posted for tenant={}: {}", summary, tenantId, reason);
        accountingFacade.recordPostingFailure(tenantId, key, summary, reason);
    }

    private RefundResponse toResponse(RecAgencyRefund r) {
        return new RefundResponse(r.getId(), r.getInvoiceId(), r.getAmount(), r.getRefundedOn(), r.getMethod(), r.getReference(),
                r.getRecordedByName(), r.getCreatedAt());
    }
}

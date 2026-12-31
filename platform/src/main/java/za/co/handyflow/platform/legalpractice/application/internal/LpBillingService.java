package za.co.handyflow.platform.legalpractice.application.internal;

import za.co.handyflow.platform.shared.InvoiceVat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.legalpractice.domain.model.LpClient;
import za.co.handyflow.platform.legalpractice.domain.model.LpDisbursement;
import za.co.handyflow.platform.legalpractice.domain.model.LpInvoice;
import za.co.handyflow.platform.legalpractice.domain.model.LpInvoicePayment;
import za.co.handyflow.platform.legalpractice.domain.model.LpTimeEntry;
import za.co.handyflow.platform.legalpractice.domain.repository.*;
import za.co.handyflow.platform.legalpractice.dto.GenerateInvoiceRequest;
import za.co.handyflow.platform.legalpractice.dto.LpInvoiceResponse;
import za.co.handyflow.platform.legalpractice.dto.RecordInvoicePaymentRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Turns billable work into an {@link LpInvoice}, and records what a client
 * pays against one — the module's other centerpiece service alongside
 * {@code LpTrustTransactionService}, mirroring
 * {@code AccountantService.generateFeeNote()}/{@code recordPayment()}'s own
 * shape (confirmed by direct source read).
 * <p>
 * A draft is not in the ledger. Issuing it ({@code markSent}), a payment by the client ({@code recordPayment}), money drawn from trust
 * ({@code LpTrustTransactionService.transferToBusiness}) and a write-off are; see {@link LpAccountingPoster} for the entries.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LpBillingService {

    private final LpInvoiceRepository invoiceRepo;
    private final LpTimeEntryRepository timeEntryRepo;
    private final LpDisbursementRepository disbursementRepo;
    private final LpClientRepository clientRepo;
    private final LpAccountingPoster accountingPoster;
    private final InvoiceVat vat;
    private final LpWallGuard walls;
    private final TenantNumberingFacade numbering;
    private final LpInvoicePaymentRepository paymentRepo;
    private final LpPostingSettings posting;
    private final LpPostingService ledger;

    @Transactional(readOnly = true)
    public Page<LpInvoiceResponse> listForClient(TenantId tenantId, UUID clientId, Pageable pageable) {
        walls.requireClientAccess(tenantId, clientId);
        var barred = walls.barred(tenantId);
        return invoiceRepo.findAllForClientExcluding(tenantId, clientId, barred.matterIds(), pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public Page<LpInvoiceResponse> listForFirm(TenantId tenantId, Pageable pageable) {
        var barred = walls.barred(tenantId);
        return invoiceRepo.findAllForFirmExcluding(tenantId, barred.matterIds(), barred.clientIds(), pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public LpInvoiceResponse getInvoice(TenantId tenantId, UUID invoiceId) {
        return toResponse(findOwn(tenantId, invoiceId));
    }

    /**
     * Loads and validates every referenced {@link LpTimeEntry}/
     * {@link LpDisbursement} (must be UNBILLED, must belong to the given
     * matter), sums {@code lineTotal()}/{@code amount} into a subtotal
     * (falling back to {@code req.fixedFeeAmount()} when both id lists are
     * empty — a FIXED_FEE matter or a retainer-only invoice), calls
     * {@link LpInvoice#create}, persists it, then calls
     * {@code markBilled(invoice.getId())} on every one of those rows in
     * this same transaction.
     */
    @Transactional
    public LpInvoiceResponse generateInvoice(TenantId tenantId, GenerateInvoiceRequest req) {
        LpClient client = clientRepo.findActiveById(tenantId, req.clientId())
                .orElseThrow(() -> new ResourceNotFoundException("LpClient", req.clientId().toString()));
        walls.requireScopeAccess(tenantId, req.matterId(), req.clientId());

        List<UUID> timeEntryIds = req.timeEntryIds() != null ? req.timeEntryIds() : List.of();
        List<UUID> disbursementIds = req.disbursementIds() != null ? req.disbursementIds() : List.of();

        List<LpTimeEntry> timeEntries = timeEntryIds.stream()
                .map(id -> requireUnbilledTimeEntry(tenantId, id, req.matterId()))
                .toList();
        List<LpDisbursement> disbursements = disbursementIds.stream()
                .map(id -> requireUnbilledDisbursement(tenantId, id, req.matterId()))
                .toList();

        BigDecimal subtotal;
        if (!timeEntries.isEmpty() || !disbursements.isEmpty()) {
            subtotal = timeEntries.stream().map(LpTimeEntry::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add)
                    .add(disbursements.stream().map(LpDisbursement::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add));
        } else if (req.fixedFeeAmount() != null && req.fixedFeeAmount().signum() > 0) {
            subtotal = req.fixedFeeAmount();
        } else {
            throw new IllegalArgumentException(
                    "Nothing to bill — supply timeEntryIds/disbursementIds, or a positive fixedFeeAmount");
        }

        LocalDate issued = LocalDate.now();
        // Before the switch every firm was charged VAT, registered or not.
        InvoiceVat.Result tax = vat.one(tenantId, issued, InvoiceVat.Before.ticked(true), req.lowerVat(), InvoiceVat.Supply.LEGAL, subtotal);
        String invoiceNumber = nextInvoiceNumber(tenantId);
        LpInvoice invoice = LpInvoice.create(tenantId, req.clientId(), req.matterId(), invoiceNumber,
                req.description(), issued, req.dueDate(), subtotal, req.notes(), tax);
        invoiceRepo.save(invoice);

        for (LpTimeEntry entry : timeEntries) {
            entry.markBilled(invoice.getId());
            timeEntryRepo.save(entry);
        }
        for (LpDisbursement disbursement : disbursements) {
            disbursement.markBilled(invoice.getId());
            disbursementRepo.save(disbursement);
        }

        log.info("Generated legal practice invoice={} number={} client={} subtotal={} tenant={}",
                invoice.getId(), invoiceNumber, req.clientId(), subtotal, tenantId);
        return toResponse(invoice);
    }

    @Transactional
    public LpInvoiceResponse markSent(TenantId tenantId, UUID invoiceId) {
        LpInvoice invoice = lockOwn(tenantId, invoiceId);
        invoice.markSent(posting.of(tenantId).rule());
        invoiceRepo.save(invoice);
        accountingPoster.invoiceIssued(tenantId, invoice);
        return toResponse(invoice);
    }

    /**
     * Money that the client paid into the firm's business account. Kept as a row of its own, and posted by the id of that row. The same request twice is one payment.
     * Money drawn from the client's trust deposit goes through {@code LpTrustTransactionService.transferToBusiness()} instead.
     */
    @Transactional
    public LpInvoiceResponse recordPayment(TenantId tenantId, UUID invoiceId, RecordInvoicePaymentRequest req, UUID by, String byName) {
        LpInvoice invoice = lockOwn(tenantId, invoiceId);
        String key = blankToNull(req.idempotencyKey());
        if (key == null) throw refuse("The request has no idempotency key. Close the payment window and open it again.", HttpStatus.BAD_REQUEST, "IDEMPOTENCY_KEY_REQUIRED");
        var before = paymentRepo.findByRequestKey(tenantId.getValue(), key);
        if (before.isPresent()) {
            LpInvoicePayment p = before.get();
            if (p.getInvoiceId().equals(invoiceId) && p.getAmount().compareTo(req.amount()) == 0 && p.getPaymentDate().equals(req.paymentDate()) && Objects.equals(p.getBankAccountId(), req.bankAccountId()))
                return toResponse(invoice);
            throw refuse("This request was already used for another payment. Close the payment window and open it again.", HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED");
        }
        requirePayable(tenantId, invoice, req);

        invoice.applyPayment(req.amount());
        invoiceRepo.save(invoice);
        LpInvoicePayment payment = paymentRepo.save(LpInvoicePayment.of(tenantId, invoiceId, req.amount(), req.paymentDate(), req.bankAccountId(), blankToNull(req.method()), blankToNull(req.reference()), key, by, byName));
        accountingPoster.paymentReceived(tenantId, invoice, payment);

        log.info("Recorded payment={} of {} against legal practice invoice={} tenant={}", payment.getId(), req.amount(), invoiceId, tenantId);
        return toResponse(invoice);
    }

    private void requirePayable(TenantId tenantId, LpInvoice invoice, RecordInvoicePaymentRequest req) {
        if (req.amount().signum() <= 0 || req.amount().stripTrailingZeros().scale() > 2) throw refuse("Enter an amount above 0, in rand and cents.", HttpStatus.BAD_REQUEST, "PAYMENT_AMOUNT");
        if (req.amount().compareTo(invoice.getOutstandingBalance()) > 0)
            throw refuse("That is more than the R" + invoice.getOutstandingBalance() + " still outstanding on " + invoice.getInvoiceNumber() + ".", HttpStatus.BAD_REQUEST, "PAYMENT_TOO_HIGH");
        if (req.paymentDate() == null) throw refuse("Enter the day the money was received.", HttpStatus.BAD_REQUEST, "PAYMENT_DATE_REQUIRED");
        if (req.paymentDate().isAfter(LocalDate.now())) throw refuse("The payment date is in the future.", HttpStatus.BAD_REQUEST, "PAYMENT_DATE");
        if (req.bankAccountId() != null) ledger.requireBank(tenantId, req.bankAccountId());
        else if (ledger.bankRequired(tenantId)) throw refuse("Choose the bank account that received the money.", HttpStatus.BAD_REQUEST, "BANK_ACCOUNT_REQUIRED");
    }

    @Transactional
    public LpInvoiceResponse writeOff(TenantId tenantId, UUID invoiceId) {
        LpInvoice invoice = lockOwn(tenantId, invoiceId);
        invoice.writeOff();
        invoiceRepo.save(invoice);
        accountingPoster.writtenOff(tenantId, invoice);
        return toResponse(invoice);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static HandyFlowException refuse(String message, HttpStatus status, String code) { return new HandyFlowException(message, status, code); }

    private LpTimeEntry requireUnbilledTimeEntry(TenantId tenantId, UUID id, UUID matterId) {
        LpTimeEntry entry = timeEntryRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("LpTimeEntry", id.toString()));
        walls.requireMatterAccess(tenantId, entry.getMatterId());
        if (!"UNBILLED".equals(entry.getStatus())) {
            throw new IllegalStateException("Time entry " + id + " is not UNBILLED, current status: " + entry.getStatus());
        }
        if (matterId != null && !entry.getMatterId().equals(matterId)) {
            throw new IllegalArgumentException("Time entry " + id + " does not belong to matter " + matterId);
        }
        return entry;
    }

    private LpDisbursement requireUnbilledDisbursement(TenantId tenantId, UUID id, UUID matterId) {
        LpDisbursement disbursement = disbursementRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("LpDisbursement", id.toString()));
        if (!"UNBILLED".equals(disbursement.getStatus())) {
            throw new IllegalStateException("Disbursement " + id + " is not UNBILLED, current status: " + disbursement.getStatus());
        }
        walls.requireMatterAccess(tenantId, disbursement.getMatterId());
        if (matterId != null && !disbursement.getMatterId().equals(matterId)) {
            throw new IllegalArgumentException("Disbursement " + id + " does not belong to matter " + matterId);
        }
        return disbursement;
    }

    /** The platform's own counter (V1550). Counting the invoices gave two people who billed at the same moment the same number. LPINV, because INV is the company's general invoicing. */
    private String nextInvoiceNumber(TenantId tenantId) { return numbering.next(tenantId, "LEGALPRACTICE_INVOICE", "LPINV"); }

    private LpInvoice findOwn(TenantId tenantId, UUID invoiceId) { return own(tenantId, invoiceId, invoiceRepo.findActiveById(tenantId, invoiceId)); }

    /** For a change: a second one on the same invoice waits for this one. */
    private LpInvoice lockOwn(TenantId tenantId, UUID invoiceId) { return own(tenantId, invoiceId, invoiceRepo.findForUpdate(tenantId, invoiceId)); }

    private LpInvoice own(TenantId tenantId, UUID invoiceId, Optional<LpInvoice> found) {
        LpInvoice invoice = found
                .orElseThrow(() -> new ResourceNotFoundException("LpInvoice", invoiceId.toString()));
        walls.requireScopeAccess(tenantId, invoice.getMatterId(), invoice.getClientId());
        return invoice;
    }

    private LpInvoiceResponse toResponse(LpInvoice i) {
        return new LpInvoiceResponse(i.getId(), i.getClientId(), i.getMatterId(), i.getInvoiceNumber(),
                i.getDescription(), i.getIssueDate(), i.getDueDate(), i.getSubtotal(), i.getVatAmount(),
                i.getTotalAmount(), i.getAmountPaid(), i.getOutstandingBalance(), i.getStatus(), i.getNotes(),
                i.getCreatedAt(), i.getUpdatedAt(), i.getVatType(), i.getVatRate(), i.getVatReason());
    }
}

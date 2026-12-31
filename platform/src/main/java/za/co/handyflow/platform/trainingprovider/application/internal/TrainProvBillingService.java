package za.co.handyflow.platform.trainingprovider.application.internal;

import za.co.handyflow.platform.shared.InvoiceVat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.InvoicePayments;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.trainingprovider.domain.model.*;
import za.co.handyflow.platform.trainingprovider.domain.repository.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The billing centerpiece. Unlike Module 4a (which deliberately does
 * NOT post training cost to the GL), this variant genuinely bills
 * external clients, so it follows the same
 * {@code findAccountByCode}+{@code AccountingFacade} revenue-posting
 * pattern every other provider module in this codebase uses.
 * <p>
 * DELIBERATE SIMPLIFICATIONS (flagged, not silently guessed — see
 * status doc for the full list):
 * <ul>
 *   <li>Billing is per-DELEGATE-ENROLLMENT at the course's current
 *       {@code pricePerDelegate}, snapshotted onto the invoice as a
 *       total only — no separate invoice-line-item entity, same flat-
 *       entity shape {@code WhseBillingInvoice}/
 *       {@code CollAgencyCommissionInvoice} both use.</li>
 *   <li>An enrollment becomes billable once its session has STARTED
 *       (not once it's COMPLETED) — a no-show or an in-progress course
 *       is still billed, since the provider reserved the seat and ran
 *       the session regardless of whether the delegate finished it.
 *       Only a CANCELLED enrollment (withdrawn before the session)
 *       is excluded.</li>
 *   <li>VAT follows the company's setting on the issue date ({@link InvoiceVat}); how training fees are taxed waits for the tax adviser.</li>
 *   <li>First invoice's period start, with no prior invoice for this
 *       client, defaults to a one-month lookback from periodEnd —
 *       flagged as a fallback, not a confirmed business rule, same
 *       caveat Warehousing's own billing service carries.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TrainProvBillingService {

    private static final String AR_ACCOUNT_CODE = "1100";
    private static final String REVENUE_ACCOUNT_CODE = "4000";
    private static final String VAT_ACCOUNT_CODE = "2100";
    private static final int DEFAULT_PAYMENT_TERMS_DAYS = 30;

    private final TrainProvInvoiceRepository invoiceRepository;
    private final TrainProvEnrollmentRepository enrollmentRepository;
    private final TrainProvSessionRepository sessionRepository;
    private final TrainProvCourseRepository courseRepository;
    private final TrainProvClientRepository clientRepository;
    private final TrainProvNumberGenerator numberGenerator;
    private final AccountingFacade accountingFacade;
    private final InvoiceVat vat;
    private final InvoicePayments payments;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;

    @Transactional
    public TrainProvInvoice generateInvoice(TenantId tenantId, UUID clientId, LocalDate periodEnd, List<InvoiceVat.Lower> lowerVat) {
        TrainProvClient client = clientRepository.findActiveById(tenantId, clientId)
                .orElseThrow(() -> new ResourceNotFoundException("TrainProvClient", clientId.toString()));

        LocalDate periodStart = resolvePeriodStart(tenantId, clientId, periodEnd);

        List<TrainProvEnrollment> billable = enrollmentRepository.findBillableForClient(tenantId, clientId, periodEnd);
        if (billable.isEmpty()) {
            throw new IllegalStateException("No billable enrollments found for client " + clientId + " as of " + periodEnd);
        }

        BigDecimal subtotal = BigDecimal.ZERO;
        for (TrainProvEnrollment enrollment : billable) {
            TrainProvSession session = sessionRepository.findByTenantAndId(tenantId, enrollment.getSessionId())
                    .orElseThrow(() -> new ResourceNotFoundException("TrainProvSession", enrollment.getSessionId().toString()));
            TrainProvCourse course = courseRepository.findActiveById(tenantId, session.getCourseId())
                    .orElseThrow(() -> new ResourceNotFoundException("TrainProvCourse", session.getCourseId().toString()));
            subtotal = subtotal.add(course.getPricePerDelegate());
        }

        InvoiceVat.Result tax = vat.one(tenantId, LocalDate.now(), InvoiceVat.Before.none(), lowerVat, InvoiceVat.Supply.TRAINING, subtotal);
        String invoiceNumber = numberGenerator.nextInvoiceNumber(tenantId);
        TrainProvInvoice invoice = TrainProvInvoice.create(tenantId, clientId, invoiceNumber, periodStart, periodEnd,
                LocalDate.now(), LocalDate.now().plusDays(DEFAULT_PAYMENT_TERMS_DAYS), billable.size(), subtotal, tax.vat());
        invoice.recordVat(tax);
        invoice = invoiceRepository.save(invoice);

        for (TrainProvEnrollment enrollment : billable) {
            enrollment.markInvoiced();
            enrollmentRepository.save(enrollment);
        }

        postRevenueJournal(tenantId, invoice, client);

        log.info("Generated invoice={} for client={} tenant={} delegates={} subtotal={}",
                invoiceNumber, clientId, tenantId.getValue(), billable.size(), subtotal);
        return invoice;
    }

    @Transactional
    public TrainProvInvoice markSent(TenantId tenantId, UUID id) {
        TrainProvInvoice invoice = get(tenantId, id);
        invoice.markSent();
        return invoiceRepository.save(invoice);
    }

    // ── Payments ─────────────────────────────────────────────────────────────────

    private static final InvoicePayments.Biller PAYMENTS = new InvoicePayments.Biller("trainingprovider", "Training invoice", "trainprov_invoices", "trainprov_invoice_payments",
            List.of("TRAININGPROVIDER_ADMIN"));

    /** Money received from the client. A row of its own in {@link InvoicePayments}, which also posts it. */
    @Transactional
    public TrainProvInvoice recordPayment(TenantId tenantId, UUID invoiceId, InvoicePayments.Received received, UUID by, String byName) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        TrainProvInvoice invoice = get(tenantId, invoiceId);
        if (payments.repeated(tenantId, PAYMENTS, invoiceId, received)) return invoice;
        if ("DRAFT".equals(invoice.getStatus())) {
            throw new HandyFlowException("Send the invoice first. Then a payment can be recorded.", HttpStatus.CONFLICT, "INVOICE_NOT_PAYABLE");
        }
        payments.record(tenantId, PAYMENTS, invoiceId, invoice.getInvoiceNumber(), invoice.balance(), received, accountingOn(tenantId), by, byName);
        invoice.recordPayment(received.amount());
        return invoiceRepository.save(invoice);
    }

    @Transactional(readOnly = true)
    public InvoicePayments.Overview payments(TenantId tenantId, UUID invoiceId) {
        get(tenantId, invoiceId);
        return payments.overview(tenantId, PAYMENTS, invoiceId, accountingOn(tenantId));
    }

    /** Takes a payment back. Above the limit it waits for a second person, and the invoice stays as it is until then. */
    @Transactional
    public TrainProvInvoice reversePayment(TenantId tenantId, UUID invoiceId, UUID paymentId, String reason, UUID by, String byName) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        TrainProvInvoice invoice = get(tenantId, invoiceId);
        payments.reverse(tenantId, PAYMENTS, invoiceId, invoice.getInvoiceNumber(), paymentId, reason, by, byName).ifPresent(invoice::reversePayment);
        return invoiceRepository.save(invoice);
    }

    @Transactional
    public TrainProvInvoice approveReversal(TenantId tenantId, UUID invoiceId, UUID paymentId, UUID by, String byName) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        TrainProvInvoice invoice = get(tenantId, invoiceId);
        invoice.reversePayment(payments.approveReversal(tenantId, PAYMENTS, invoiceId, invoice.getInvoiceNumber(), paymentId, by, byName));
        return invoiceRepository.save(invoice);
    }

    @Transactional
    public void declineReversal(TenantId tenantId, UUID invoiceId, UUID paymentId) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        payments.declineReversal(tenantId, PAYMENTS, invoiceId, get(tenantId, invoiceId).getInvoiceNumber(), paymentId);
    }

    @Transactional
    public void postPaymentAgain(TenantId tenantId, UUID invoiceId, UUID paymentId, UUID bankAccountId) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        payments.postAgain(tenantId, PAYMENTS, invoiceId, get(tenantId, invoiceId).getInvoiceNumber(), paymentId, bankAccountId);
    }

    private boolean accountingOn(TenantId tenantId) { return seams == null || !seams.skip(tenantId, "accounting", "trainingprovider:payment"); }

    public TrainProvInvoice get(TenantId tenantId, UUID id) {
        return invoiceRepository.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("TrainProvInvoice", id.toString()));
    }

    public Page<TrainProvInvoice> list(TenantId tenantId, UUID clientId, Pageable pageable) {
        return invoiceRepository.findAllForClient(tenantId, clientId, pageable);
    }

    private LocalDate resolvePeriodStart(TenantId tenantId, UUID clientId, LocalDate periodEnd) {
        return invoiceRepository.findAllForClientList(tenantId, clientId).stream()
                .findFirst() // list is ordered by periodEnd DESC — the most recent invoice
                .map(TrainProvInvoice::getPeriodEnd)
                .orElseGet(() -> periodEnd.minusMonths(1));
    }

    /**
     * Same {@code findAccountByCode}+try/catch-swallow pattern every
     * other revenue-posting provider module in this codebase uses
     * (ClinicBillingService, ExpenseAccountingPoster, POS) — a posting
     * failure must never undo or block the invoice itself, which is
     * already saved by the time this runs.
     */
    private void postRevenueJournal(TenantId tenantId, TrainProvInvoice invoice, TrainProvClient client) {
        if (seams != null && seams.skip(tenantId, "accounting", "trainingprovider:invoice")) return;
        try {
            List<AccountResponse> accounts = accountingFacade.getAccounts(tenantId);
            UUID arAccountId = findAccountByCode(accounts, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(accounts, REVENUE_ACCOUNT_CODE);

            if (arAccountId == null || revenueAccountId == null) {
                accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("trainingprovider", "invoice-issued", invoice.getId()),
                        "Training provider invoice " + invoice.getInvoiceNumber(), "Chart of Accounts is missing account " + (arAccountId == null ? AR_ACCOUNT_CODE : REVENUE_ACCOUNT_CODE));
                return;
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    arAccountId, "Training invoice " + invoice.getInvoiceNumber() + " — " + client.getTradingName(), invoice.getTotal(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    revenueAccountId, "Training revenue — " + client.getTradingName(), null, invoice.getSubtotal()));
            if (invoice.getVatAmount().signum() > 0) {
                UUID vatAccountId = findAccountByCode(accounts, VAT_ACCOUNT_CODE);
                if (vatAccountId == null) {
                    accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("trainingprovider", "invoice-issued", invoice.getId()),
                            "Training provider invoice " + invoice.getInvoiceNumber(), "Chart of Accounts is missing account " + VAT_ACCOUNT_CODE + " (output VAT)");
                    return;
                }
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, "VAT output — " + invoice.getInvoiceNumber(), null, invoice.getVatAmount()));
            }

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Training provider invoice " + invoice.getInvoiceNumber(),
                    invoice.getInvoiceNumber(), "MANUAL", lines);

            // Finance patch F3/F4: posted once per business event, in its own transaction; a failure is queued in Accounting.
            JournalEntryResponse created = accountingFacade.postOnceOrRecord(tenantId, PostingKeys.of("trainingprovider", "invoice-issued", invoice.getId()), req);
            log.info("Posted revenue journal for invoice={} tenant={} amount={}",
                    invoice.getInvoiceNumber(), tenantId.getValue(), invoice.getTotal());
        } catch (Exception e) {
            log.error("Failed to post revenue journal for invoice={} tenant={}: {}",
                    invoice.getInvoiceNumber(), tenantId.getValue(), e.getMessage(), e);
        }
    }

    private UUID findAccountByCode(List<AccountResponse> accounts, String code) {
        return accounts.stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(AccountResponse::id)
                .findFirst()
                .orElse(null);
    }
}

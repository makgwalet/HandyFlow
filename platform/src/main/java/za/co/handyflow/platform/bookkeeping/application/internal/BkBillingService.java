package za.co.handyflow.platform.bookkeeping.application.internal;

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
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.bookkeeping.domain.model.BkClient;
import za.co.handyflow.platform.bookkeeping.domain.model.BkInvoice;
import za.co.handyflow.platform.bookkeeping.domain.model.BkServiceAgreement;
import za.co.handyflow.platform.bookkeeping.domain.model.BkTimeEntry;
import za.co.handyflow.platform.bookkeeping.domain.repository.*;
import za.co.handyflow.platform.bookkeeping.dto.BkInvoiceResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The billing centerpiece — a DIRECT PORT of {@code FmBillingService}'s
 * own resolution logic (per the build brief, confirmed identical in shape
 * to {@code TrainProvBillingService} too): this practice genuinely bills
 * external clients, so it follows the same {@code findAccountByCode} +
 * {@code AccountingFacade} revenue-posting pattern every other
 * provider module in this codebase uses — posting the PRACTICE's OWN
 * revenue, never touching a client's own books (those live entirely in
 * this module's own {@code Bk}-prefixed tables).
 * <p>
 * BILLING RESOLUTION (per {@code generateInvoice} call, one client/one
 * period at a time):
 * <ol>
 *   <li>Look up the client's agreements ACTIVE as of {@code periodStart}
 *       ({@link BkServiceAgreementRepository#findActiveAsOfDate}). If one
 *       of them is a RETAINER, the invoice subtotal is that agreement's
 *       flat {@code monthlyFee} and no time entry is touched.</li>
 *   <li>Otherwise, the subtotal is the sum of {@code lineTotal()} across
 *       the client's UNBILLED, billable {@link BkTimeEntry} records dated
 *       within {@code [periodStart, periodEnd]} — each is then marked
 *       {@code BILLED} against the new invoice.</li>
 * </ol>
 * DELIBERATE SIMPLIFICATIONS (flagged, not silently guessed):
 * <ul>
 *   <li>VAT follows the company's setting on the issue date ({@link InvoiceVat}).</li>
 *   <li>Payment terms are a flat 30 days from issue date.</li>
 *   <li>If more than one RETAINER agreement is somehow active for a client
 *       at the same time, the first one returned is used — a data-hygiene
 *       issue for {@code BkServiceAgreementService}'s callers to prevent,
 *       not something this service reconciles.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BkBillingService {

    private static final String AR_ACCOUNT_CODE = "1100";
    private static final String REVENUE_ACCOUNT_CODE = "4000";
    private static final String VAT_ACCOUNT_CODE = "2100";
    private static final int DEFAULT_PAYMENT_TERMS_DAYS = 30;

    private final BkInvoiceRepository invoiceRepository;
    private final BkClientRepository clientRepository;
    private final BkServiceAgreementRepository serviceAgreementRepository;
    private final BkTimeEntryRepository timeEntryRepository;
    private final BkNumberGenerator numberGenerator;
    private final AccountingFacade accountingFacade;
    private final AuditTrailFacade trail;
    private final InvoiceVat vat;
    private final InvoicePayments payments;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;

    @Transactional(readOnly = true)
    public Page<BkInvoiceResponse> getInvoices(TenantId tenantId, UUID clientId, Pageable pageable) {
        return invoiceRepository.findAllActiveForClient(tenantId, clientId, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public BkInvoiceResponse getInvoice(TenantId tenantId, UUID id) {
        return toResponse(findInvoice(tenantId, id));
    }

    @Transactional
    public BkInvoiceResponse generateInvoice(TenantId tenantId, UUID clientId, LocalDate periodStart, LocalDate periodEnd, List<InvoiceVat.Lower> lowerVat) {
        BkClient client = clientRepository.findActiveById(tenantId, clientId)
                .orElseThrow(() -> new ResourceNotFoundException("BkClient", clientId.toString()));
        if (periodEnd.isBefore(periodStart)) {
            throw new IllegalArgumentException("periodEnd must not be before periodStart");
        }

        BkServiceAgreement retainerAgreement = serviceAgreementRepository.findActiveAsOfDate(tenantId, clientId, periodStart)
                .stream().filter(BkServiceAgreement::isRetainer).findFirst().orElse(null);

        BigDecimal subtotal;
        List<BkTimeEntry> billableTimeEntries;

        if (retainerAgreement != null) {
            // A flat fee is charged once for each period: refuse a second invoice over days already invoiced.
            invoiceRepository.findAllForClientList(tenantId, clientId).stream()
                    .filter(i -> !BkInvoiceVoidRules.VOID.equals(i.getStatus()) && BkBillingRules.overlaps(periodStart, periodEnd, i.getPeriodStart(), i.getPeriodEnd()))
                    .findFirst()
                    .ifPresent(i -> {
                        throw new HandyFlowException(BkBillingRules.retainerOverlapMessage(i.getInvoiceNumber(), i.getPeriodStart(), i.getPeriodEnd()),
                                HttpStatus.CONFLICT, "RETAINER_ALREADY_INVOICED");
                    });
            subtotal = retainerAgreement.getMonthlyFee();
            billableTimeEntries = List.of();
        } else {
            billableTimeEntries = timeEntryRepository.findUnbilledInRange(tenantId, clientId, periodStart, periodEnd);
            subtotal = billableTimeEntries.stream().map(BkTimeEntry::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        if (subtotal == null || subtotal.signum() <= 0) {
            throw new IllegalStateException("Nothing to bill for this client in this period");
        }

        LocalDate issueDate = LocalDate.now();
        InvoiceVat.Result tax = vat.one(tenantId, issueDate, InvoiceVat.Before.none(), lowerVat, InvoiceVat.Supply.BOOKKEEPING, subtotal);
        String invoiceNumber = numberGenerator.nextInvoiceNumber(tenantId);
        BkInvoice invoice = BkInvoice.create(tenantId, clientId, invoiceNumber, periodStart, periodEnd,
                issueDate, issueDate.plusDays(DEFAULT_PAYMENT_TERMS_DAYS), subtotal, tax.vat());
        invoice.recordVat(tax);
        invoice = invoiceRepository.save(invoice);

        for (BkTimeEntry entry : billableTimeEntries) {
            entry.markBilled(invoice.getId());
            timeEntryRepository.save(entry);
        }

        postRevenueJournal(tenantId, invoice, client);
        trail.record(tenantId, "BK_INVOICE_GENERATED", "BK_INVOICE", invoice.getId(), Map.of(),
                Map.of("number", invoiceNumber, "client", clientId.toString(), "total", invoice.getTotal().toPlainString(),
                        "from", periodStart.toString(), "to", periodEnd.toString(), "basis", retainerAgreement != null ? "RETAINER" : "TIME"));

        log.info("Bookkeeping invoice generated number={} client={} tenant={} subtotal={} timeEntries={}",
                invoiceNumber, clientId, tenantId.getValue(), subtotal, billableTimeEntries.size());
        return toResponse(invoice);
    }

    @Transactional
    public BkInvoiceResponse sendInvoice(TenantId tenantId, UUID invoiceId) {
        BkInvoice invoice = findInvoice(tenantId, invoiceId);
        invoice.markSent();
        invoiceRepository.save(invoice);
        return toResponse(invoice);
    }

    // ── Payments ─────────────────────────────────────────────────────────────────

    private static final InvoicePayments.Biller PAYMENTS = new InvoicePayments.Biller("bookkeeping", "Bookkeeping invoice", "bk_invoices", "bk_invoice_payments",
            List.of("BOOKKEEPING_BILLING", "BOOKKEEPING_ADMIN"));

    /** Money received from the client. A row of its own in {@link InvoicePayments}, which also posts it. */
    @Transactional
    public BkInvoiceResponse recordPayment(TenantId tenantId, UUID invoiceId, InvoicePayments.Received received, UUID by, String byName) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        BkInvoice invoice = findInvoice(tenantId, invoiceId);
        if (payments.repeated(tenantId, PAYMENTS, invoiceId, received)) return toResponse(invoice);
        if ("DRAFT".equals(invoice.getStatus()) || BkInvoiceVoidRules.VOID.equals(invoice.getStatus())) {
            throw new HandyFlowException("Only an invoice that was sent, and is not void, can be paid.", HttpStatus.CONFLICT, "INVOICE_NOT_PAYABLE");
        }
        payments.record(tenantId, PAYMENTS, invoiceId, invoice.getInvoiceNumber(), invoice.balance(), received, accountingOn(tenantId), by, byName);
        invoice.recordPayment(received.amount());
        return toResponse(invoiceRepository.save(invoice));
    }

    @Transactional(readOnly = true)
    public InvoicePayments.Overview payments(TenantId tenantId, UUID invoiceId) {
        findInvoice(tenantId, invoiceId);
        return payments.overview(tenantId, PAYMENTS, invoiceId, accountingOn(tenantId));
    }

    /** Takes a payment back. Above the limit it waits for a second person, and the invoice stays as it is until then. */
    @Transactional
    public BkInvoiceResponse reversePayment(TenantId tenantId, UUID invoiceId, UUID paymentId, String reason, UUID by, String byName) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        BkInvoice invoice = findInvoice(tenantId, invoiceId);
        payments.reverse(tenantId, PAYMENTS, invoiceId, invoice.getInvoiceNumber(), paymentId, reason, by, byName).ifPresent(invoice::reversePayment);
        return toResponse(invoiceRepository.save(invoice));
    }

    @Transactional
    public BkInvoiceResponse approveReversal(TenantId tenantId, UUID invoiceId, UUID paymentId, UUID by, String byName) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        BkInvoice invoice = findInvoice(tenantId, invoiceId);
        invoice.reversePayment(payments.approveReversal(tenantId, PAYMENTS, invoiceId, invoice.getInvoiceNumber(), paymentId, by, byName));
        return toResponse(invoiceRepository.save(invoice));
    }

    @Transactional
    public void declineReversal(TenantId tenantId, UUID invoiceId, UUID paymentId) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        payments.declineReversal(tenantId, PAYMENTS, invoiceId, findInvoice(tenantId, invoiceId).getInvoiceNumber(), paymentId);
    }

    @Transactional
    public void postPaymentAgain(TenantId tenantId, UUID invoiceId, UUID paymentId, UUID bankAccountId) {
        payments.lock(tenantId, PAYMENTS, invoiceId);
        payments.postAgain(tenantId, PAYMENTS, invoiceId, findInvoice(tenantId, invoiceId).getInvoiceNumber(), paymentId, bankAccountId);
    }

    private boolean accountingOn(TenantId tenantId) { return seams == null || !seams.skip(tenantId, "accounting", "bookkeeping:payment"); }

    public record VoidResult(BkInvoiceResponse invoice, int timeEntriesReleased, boolean ledgerReversed, String advice) {}

    /**
     * Voids an invoice raised by mistake. Only one with no payment on it. The invoice stays, marked VOID with who, when and why; any time billed on it is
     * given back to be billed again; and an opposite entry (debit revenue, credit debtors) is posted to Accounting, once, with the same call that posted the
     * invoice. Accounting is not edited. If that entry cannot be posted it is queued under Accounting's posting problems and the result says so.
     */
    @Transactional
    public VoidResult voidInvoice(TenantId tenantId, UUID invoiceId, UUID by, String reason) {
        BkInvoice invoice = findInvoice(tenantId, invoiceId);
        String problem = BkInvoiceVoidRules.problem(invoice.getStatus(), invoice.getAmountPaid(), reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "INVOICE_VOID_NOT_ALLOWED");
        String why = reason.trim();
        String before = invoice.getStatus();
        invoice.markVoid(by, why);
        invoiceRepository.save(invoice);
        List<BkTimeEntry> released = timeEntryRepository.findByInvoice(tenantId, invoice.getId());
        for (BkTimeEntry t : released) { t.releaseFromInvoice(); timeEntryRepository.save(t); }
        boolean reversed = postVoidJournal(tenantId, invoice);
        trail.record(tenantId, "BK_INVOICE_VOIDED", "BK_INVOICE", invoice.getId(), Map.of("status", before),
                Map.of("number", invoice.getInvoiceNumber(), "total", invoice.getTotal().toPlainString(), "by", String.valueOf(by), "reason", why,
                        "timeEntriesReleased", released.size(), "ledgerReversed", reversed));
        log.info("Bookkeeping invoice {} voided tenant={} timeEntriesReleased={} ledgerReversed={}", invoice.getInvoiceNumber(), tenantId.getValue(), released.size(), reversed);
        String advice = reversed ? "" : "The reversing entry could not be posted to Accounting just now. It has been queued under Accounting's posting problems; retry it there so the revenue and debtors figures come right.";
        return new VoidResult(toResponse(invoice), released.size(), reversed, advice);
    }

    /** The opposite of {@link #postRevenueJournal}: debit revenue, credit debtors, once per invoice. Returns false (and queues it) rather than failing the void. */
    private boolean postVoidJournal(TenantId tenantId, BkInvoice invoice) {
        if (seams != null && seams.skip(tenantId, "accounting", "bookkeeping:invoice")) return true;
        try {
            List<AccountResponse> accounts = accountingFacade.getAccounts(tenantId);
            UUID arAccountId = findAccountByCode(accounts, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(accounts, REVENUE_ACCOUNT_CODE);
            String source = PostingKeys.of("bookkeeping", "invoice-voided", invoice.getId());
            if (arAccountId == null || revenueAccountId == null) {
                accountingFacade.recordPostingFailure(tenantId, source, "Bookkeeping invoice " + invoice.getInvoiceNumber() + " voided",
                        "Chart of Accounts is missing account " + AR_ACCOUNT_CODE + " or " + REVENUE_ACCOUNT_CODE);
                return false;
            }
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(revenueAccountId, "Void of bookkeeping invoice " + invoice.getInvoiceNumber(), invoice.getSubtotal(), null));
            if (invoice.getVatAmount().signum() > 0) {
                UUID vatAccountId = findAccountByCode(accounts, VAT_ACCOUNT_CODE);
                if (vatAccountId == null) {
                    accountingFacade.recordPostingFailure(tenantId, source, "Bookkeeping invoice " + invoice.getInvoiceNumber() + " voided", "Chart of Accounts is missing account " + VAT_ACCOUNT_CODE + " (output VAT)");
                    return false;
                }
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, "Void VAT — " + invoice.getInvoiceNumber(), invoice.getVatAmount(), null));
            }
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(arAccountId, "Void of bookkeeping invoice " + invoice.getInvoiceNumber(), null, invoice.getTotal()));
            accountingFacade.postOnceOrRecord(tenantId, source, new CreateJournalEntryRequest(LocalDate.now(),
                    "Void of bookkeeping invoice " + invoice.getInvoiceNumber(), invoice.getInvoiceNumber() + "-VOID", "MANUAL", lines));
            return true;
        } catch (Exception e) {
            log.error("Failed to post the reversing journal for voided bookkeeping invoice={} tenant={}: {}", invoice.getInvoiceNumber(), tenantId.getValue(), e.getMessage(), e);
            return false;
        }
    }

    BkInvoice findInvoice(TenantId tenantId, UUID id) {
        return invoiceRepository.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("BkInvoice", id.toString()));
    }

    /**
     * Same {@code findAccountByCode}+try/catch-swallow pattern every other
     * revenue-posting provider module in this codebase uses — a posting
     * failure must never undo or block the invoice itself, which is
     * already saved by the time this runs.
     */
    private void postRevenueJournal(TenantId tenantId, BkInvoice invoice, BkClient client) {
        if (seams != null && seams.skip(tenantId, "accounting", "bookkeeping:invoice")) return;
        try {
            List<AccountResponse> accounts = accountingFacade.getAccounts(tenantId);
            UUID arAccountId = findAccountByCode(accounts, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(accounts, REVENUE_ACCOUNT_CODE);

            if (arAccountId == null || revenueAccountId == null) {
                accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("bookkeeping", "invoice-issued", invoice.getId()),
                        "Bookkeeping invoice " + invoice.getInvoiceNumber(), "Chart of Accounts is missing account " + (arAccountId == null ? AR_ACCOUNT_CODE : REVENUE_ACCOUNT_CODE));
                return;
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    arAccountId, "Bookkeeping invoice " + invoice.getInvoiceNumber() + " — " + client.getTradingName(), invoice.getTotal(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    revenueAccountId, "Bookkeeping services revenue — " + client.getTradingName(), null, invoice.getSubtotal()));
            if (invoice.getVatAmount().signum() > 0) {
                UUID vatAccountId = findAccountByCode(accounts, VAT_ACCOUNT_CODE);
                if (vatAccountId == null) {
                    accountingFacade.recordPostingFailure(tenantId, PostingKeys.of("bookkeeping", "invoice-issued", invoice.getId()),
                            "Bookkeeping invoice " + invoice.getInvoiceNumber(), "Chart of Accounts is missing account " + VAT_ACCOUNT_CODE + " (output VAT)");
                    return;
                }
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, "VAT output — " + invoice.getInvoiceNumber(), null, invoice.getVatAmount()));
            }

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Bookkeeping invoice " + invoice.getInvoiceNumber(),
                    invoice.getInvoiceNumber(), "MANUAL", lines);

            // Finance patch F3/F4: posted once per business event, in its own transaction; a failure is queued in Accounting.
            JournalEntryResponse created = accountingFacade.postOnceOrRecord(tenantId, PostingKeys.of("bookkeeping", "invoice-issued", invoice.getId()), req);
            log.info("Posted revenue journal for bookkeeping invoice={} tenant={} amount={}",
                    invoice.getInvoiceNumber(), tenantId.getValue(), invoice.getTotal());
        } catch (Exception e) {
            log.error("Failed to post revenue journal for bookkeeping invoice={} tenant={}: {}",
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

    private BkInvoiceResponse toResponse(BkInvoice i) {
        return new BkInvoiceResponse(i.getId(), i.getClientId(), i.getInvoiceNumber(), i.getPeriodStart(), i.getPeriodEnd(),
                i.getIssueDate(), i.getDueDate(), i.getSubtotal(), i.getVatAmount(), i.getTotal(), i.getAmountPaid(),
                i.balance(), i.getStatus(), i.getCreatedAt(), i.getVatType(), i.getVatRate(), i.getVatReason());
    }
}

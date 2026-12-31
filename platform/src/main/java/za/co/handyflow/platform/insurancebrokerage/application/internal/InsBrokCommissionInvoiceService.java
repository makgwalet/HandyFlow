package za.co.handyflow.platform.insurancebrokerage.application.internal;

import za.co.handyflow.platform.shared.InvoiceVat;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokClient;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokCommissionInvoice;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokPolicy;
import za.co.handyflow.platform.insurancebrokerage.domain.repository.InsBrokCommissionInvoiceRepository;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokCreditNoteRules;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Commission issuance and the ONLY GL-posting path in this module —
 * mirrors {@code CollAgencyTrustTransactionService.processRemittance()}'s
 * own commission leg exactly (same AR/Revenue/VAT account codes, same
 * three-method {@code AccountingFacade} call sequence, same "log and
 * skip, never block or guess" behaviour when the Chart of Accounts is
 * missing an account). See {@code InsBrokCommissionInvoice}'s own
 * Javadoc for why settlement (recordPayment) does not itself post a
 * second GL journal.
 * <p>
 * {@code issueForPolicy()} is called from EXACTLY ONE place —
 * {@code InsBrokPolicyService.activate()} and
 * {@code InsBrokPolicyService.renew()} (which activates the new term
 * directly) — never independently, same "creation only ever happens as
 * part of the triggering business event" discipline
 * {@code CollAgencyCommissionInvoiceService} already documents for its
 * own {@code processRemittance()}-only creation path.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InsBrokCommissionInvoiceService {

    private static final String AR_ACCOUNT_CODE = "1100";      // Accounts Receivable
    private static final String REVENUE_ACCOUNT_CODE = "4000"; // Revenue/Sales
    private static final String VAT_ACCOUNT_CODE = "2100";     // VAT Output

    private final InsBrokCommissionInvoiceRepository repository;
    private final InsBrokClientService clientService;
    private final InsBrokNumberGenerator numberGenerator;
    private final InsBrokAccessService access;
    private final AccountingFacade accountingFacade;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final InsBrokSettingsService settingsService;
    private final InsBrokHistoryService history;
    private final InvoiceVat vat;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;

    @Transactional(readOnly = true)
    public Page<InsBrokCommissionInvoice> listForClient(TenantId tenantId, UUID clientId, Pageable pageable) {
        access.requireClient(tenantId, clientId);
        return repository.findByClient(tenantId.getValue(), clientId, pageable);
    }

    @Transactional(readOnly = true)
    public Page<InsBrokCommissionInvoice> listAll(TenantId tenantId, Pageable pageable) {
        InsBrokAccessService.ClientScope s = access.scope(tenantId);
        return !s.limited() ? repository.findAllForTenant(tenantId.getValue(), pageable)
                : repository.findAllInScope(tenantId.getValue(), s.useAdviser(), s.adviserParam(), s.useBranch(), s.branchParam(), pageable);
    }

    @Transactional(readOnly = true)
    public InsBrokCommissionInvoice get(TenantId tenantId, UUID id) {
        return findActive(tenantId, id);
    }

    /**
     * Creates and immediately issues one commission invoice for the given
     * ACTIVE policy term, then posts its revenue journal. Called from
     * {@code InsBrokPolicyService} only, at the moment a policy reaches
     * ACTIVE (new business or renewal) — never called for a QUOTE or
     * BOUND policy, and never called twice for the same policy row
     * (each renewal is a NEW row with its own id, so
     * {@code findByPolicy()} staying empty for that new row's id is what
     * guarantees idempotency here rather than a separate flag).
     */
    @Transactional
    public InsBrokCommissionInvoice issueForPolicy(TenantId tenantId, InsBrokPolicy policy) {
        if (repository.findByPolicy(tenantId.getValue(), policy.getId()).isPresent()) {
            throw new IllegalStateException(
                    "A commission invoice already exists for policy " + policy.getId() + " — this should never happen "
                            + "(each policy term/row is only ever activated once)");
        }

        InsBrokClient client = clientService.findActive(tenantId, policy.getClientId());
        BigDecimal ratePct = resolveCommissionRate(policy, client);
        BigDecimal premium = policy.getPremiumAmount() == null ? BigDecimal.ZERO : policy.getPremiumAmount();
        BigDecimal commission = premium.multiply(ratePct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);

        String invoiceNumber = numberGenerator.nextCommissionInvoiceNumber(tenantId);
        String description = "Commission on policy " + (policy.getPolicyNumber() != null ? policy.getPolicyNumber()
                : policy.getId()) + " (" + ratePct + "% of premium R" + premium + ")";
        LocalDate invoiceDate = LocalDate.now();
        // The brokerage's own rate (0 until an admin sets it) until its VAT setting counts in every module.
        InvoiceVat.Result tax = vat.one(tenantId, invoiceDate, InvoiceVat.Before.rate(settingsService.vatRatePct(tenantId)), null, InvoiceVat.Supply.INSURANCE_COMMISSION, commission);

        InsBrokCommissionInvoice invoice = InsBrokCommissionInvoice.create(tenantId.getValue(), client.getId(),
                policy.getId(), invoiceNumber, description, invoiceDate, invoiceDate.plusDays(30), commission,
                tax.vat());
        invoice.recordVat(tax);
        invoice = repository.save(invoice);
        invoice.markSent();
        invoice = repository.save(invoice);

        postCommissionRevenueJournal(tenantId, invoice, commission, tax.vat());
        history.record(tenantId, "COMMISSION_INVOICE", invoice.getId(), "ISSUED", "Commission invoice " + invoiceNumber + " issued for R" + invoice.getTotal());

        log.info("[InsuranceBrokerage] Commission invoice {} issued tenant={} client={} policy={} amount={}",
                invoiceNumber, tenantId.getValue(), client.getId(), policy.getId(), invoice.getTotal());
        return invoice;
    }

    @Transactional
    public InsBrokCommissionInvoice recordPayment(TenantId tenantId, UUID id, BigDecimal amount) {
        return recordPayment(tenantId, id, amount, null, null);
    }

    @Transactional
    public InsBrokCommissionInvoice recordPayment(TenantId tenantId, UUID id, BigDecimal amount, UUID recordedBy) {
        return recordPayment(tenantId, id, amount, recordedBy, null);
    }

    /**
     * Records a payment, refusing one that is more than the balance or that repeats the same amount on this invoice within a couple of
     * minutes, and keeps a row for it (BRK-03). With a bank account the payment is also posted to the ledger once.
     */
    @Transactional
    public InsBrokCommissionInvoice recordPayment(TenantId tenantId, UUID id, BigDecimal amount, UUID recordedBy, UUID bankAccountId) {
        InsBrokCommissionInvoice invoice = findActive(tenantId, id);
        InsBrokRules.requirePayment(invoice.balance(), amount);
        Integer repeats = jdbc.queryForObject("SELECT count(*) FROM insbrok_commission_payments WHERE tenant_id = ? AND invoice_id = ? "
                + "AND amount = ? AND recorded_at > now() - make_interval(mins => ?)", Integer.class,
                tenantId.getValue(), invoice.getId(), amount, InsBrokRules.DUPLICATE_WINDOW_MINUTES);
        if (repeats != null && repeats > 0) throw new IllegalStateException(InsBrokRules.DUPLICATE_PAYMENT);
        UUID bankGl = null;
        if (bankAccountId != null) {
            bankGl = accountingFacade.resolveBankAccountGL(tenantId, bankAccountId).orElseThrow(() -> new IllegalArgumentException(
                    "That bank account is not linked to the ledger. Link it first, or record the payment without a bank account."));
        }
        invoice.recordPayment(amount);
        invoice = repository.save(invoice);
        repository.flush();
        history.record(tenantId, "COMMISSION_INVOICE", invoice.getId(), "PAYMENT_RECORDED", "Payment of R" + amount + " recorded"
                + (bankGl != null ? " and posted to the ledger" : ""));
        UUID paymentId = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_commission_payments (id, tenant_id, invoice_id, amount, recorded_by, bank_account_id) VALUES (?, ?, ?, ?, ?, ?)",
                paymentId, tenantId.getValue(), invoice.getId(), amount, recordedBy, bankAccountId);
        if (bankGl != null) postPaymentJournal(tenantId, invoice, paymentId, amount, bankGl);
        return invoice;
    }

    /** Money in the bank, receivable cleared. Posted once per payment; a failure is queued in Accounting for a person, never lost. */
    private void postPaymentJournal(TenantId tenantId, InsBrokCommissionInvoice invoice, UUID paymentId, BigDecimal amount, UUID bankGl) {
        if (seams != null && seams.skip(tenantId, "accounting", "insurancebrokerage:commission-payment")) return;
        String key = PostingKeys.of("insurancebrokerage", "commission-payment", paymentId);
        String summary = "Commission payment R" + amount + " on " + invoice.getInvoiceNumber();
        try {
            UUID arAccountId = findAccountId(accountingFacade.getAccounts(tenantId), AR_ACCOUNT_CODE);
            if (arAccountId == null) {
                accountingFacade.recordPostingFailure(tenantId, key, summary,
                        "The chart of accounts has no Accounts Receivable (" + AR_ACCOUNT_CODE + ") account. Post it by hand, then dismiss this.");
                return;
            }
            String memo = "Payment received — " + invoice.getInvoiceNumber();
            accountingFacade.postOnceOrRecord(tenantId, key, new CreateJournalEntryRequest(LocalDate.now(), summary, invoice.getInvoiceNumber(), "PAYMENT",
                    List.of(new CreateJournalEntryRequest.JournalLineRequest(bankGl, memo, amount, null),
                            new CreateJournalEntryRequest.JournalLineRequest(arAccountId, memo, null, amount))));
        } catch (Exception e) {
            accountingFacade.recordUnexpectedPostingFailure(tenantId, key, summary, e);
            log.error("[InsuranceBrokerage] Failed to post payment journal invoice={} tenant={}: {}", invoice.getInvoiceNumber(), tenantId.getValue(), e.getMessage(), e);
        }
    }

    /** The company's active bank accounts for the payment picker. */
    /**
     * Credits part or all of what is still owing on a sent invoice. The amount includes VAT; the VAT part follows the invoice's own recorded VAT. The credit note
     * is kept for good and the reverse of the invoice's entry (Dr revenue, Dr VAT output, Cr receivable) is posted once through the accounting facade.
     */
    @Transactional
    public InsBrokCommissionInvoice issueCreditNote(TenantId tenantId, UUID id, BigDecimal amount, String reason, UUID issuedBy) {
        InsBrokCommissionInvoice invoice = findActive(tenantId, id);
        String bad = InsBrokCreditNoteRules.problem(invoice.getStatus(), invoice.balance(), amount, reason);
        if (bad != null) throw new IllegalArgumentException(bad);
        BigDecimal vatSoFar = jdbc.queryForObject("SELECT COALESCE(SUM(vat_amount), 0) FROM insbrok_commission_credit_notes WHERE tenant_id = ? AND invoice_id = ?",
                BigDecimal.class, tenantId.getValue(), invoice.getId());
        BigDecimal vat = InsBrokCreditNoteRules.vatPart(amount, invoice.getTotal(), invoice.getVatAmount(), invoice.getCreditedAmount(), vatSoFar);
        BigDecimal subtotal = amount.subtract(vat);
        UUID noteId = UUID.randomUUID();
        String number = numberGenerator.nextCreditNoteNumber(tenantId);
        invoice.applyCredit(amount);
        invoice = repository.save(invoice);
        repository.flush();
        jdbc.update("INSERT INTO insbrok_commission_credit_notes (id, tenant_id, invoice_id, credit_note_number, subtotal, vat_amount, total, reason, issued_on, issued_by) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", noteId, tenantId.getValue(), invoice.getId(), number, subtotal, vat, amount, reason.trim(),
                za.co.handyflow.platform.shared.BusinessTime.sastToday(), issuedBy);
        history.record(tenantId, "COMMISSION_INVOICE", invoice.getId(), "CREDIT_NOTE_ISSUED", "Credit note " + number + " for R" + amount + " issued against " + invoice.getInvoiceNumber());
        postCreditNoteJournal(tenantId, invoice, noteId, number, subtotal, vat, amount);
        return invoice;
    }

    /**
     * Cancelling a policy (when the company has switched this on): credits the whole amount still owing on each of the policy's sent invoices, with the same
     * credit note and ledger reverse as a manual one. Money already paid is never touched. Returns how many credit notes were raised. Any failure stops the
     * cancel as a whole, so a policy is never cancelled with only some of its invoices credited.
     */
    @Transactional
    public int creditOpenBalancesForPolicy(TenantId tenantId, UUID policyId, UUID issuedBy) {
        List<UUID> ids = jdbc.queryForList("SELECT id FROM insbrok_commission_invoices WHERE tenant_id = ? AND policy_id = ? AND status IN ('SENT', 'PARTIAL') ORDER BY invoice_date, created_at",
                UUID.class, tenantId.getValue(), policyId);
        int raised = 0;
        for (UUID id : ids) {
            BigDecimal owing = findActive(tenantId, id).balance().setScale(2, java.math.RoundingMode.HALF_UP);
            if (owing.signum() <= 0) continue;
            issueCreditNote(tenantId, id, owing, "Policy cancelled", issuedBy);
            raised++;
        }
        return raised;
    }

    @Transactional(readOnly = true)
    public List<java.util.Map<String, Object>> creditNotes(TenantId tenantId, UUID id) {
        findActive(tenantId, id);
        return jdbc.queryForList("SELECT id, credit_note_number AS \"creditNoteNumber\", subtotal, vat_amount AS \"vatAmount\", total, reason, issued_on AS \"issuedOn\" "
                + "FROM insbrok_commission_credit_notes WHERE tenant_id = ? AND invoice_id = ? ORDER BY created_at, id", tenantId.getValue(), id);
    }

    private void postCreditNoteJournal(TenantId tenantId, InsBrokCommissionInvoice invoice, UUID noteId, String number, BigDecimal subtotal, BigDecimal vat, BigDecimal total) {
        if (seams != null && seams.skip(tenantId, "accounting", "insurancebrokerage:credit-note")) return;
        String key = PostingKeys.of("insurancebrokerage", "commission-credit-note", noteId);
        String summary = "Credit note " + number + " on " + invoice.getInvoiceNumber() + " R" + total;
        try {
            List<AccountResponse> accounts = accountingFacade.getAccounts(tenantId);
            UUID arAccountId = findAccountId(accounts, AR_ACCOUNT_CODE), revenueAccountId = findAccountId(accounts, REVENUE_ACCOUNT_CODE);
            UUID vatAccountId = vat.signum() > 0 ? findAccountId(accounts, VAT_ACCOUNT_CODE) : null;
            if (arAccountId == null || revenueAccountId == null || (vat.signum() > 0 && vatAccountId == null)) {
                accountingFacade.recordPostingFailure(tenantId, key, summary,
                        "The chart of accounts is missing Accounts Receivable (" + AR_ACCOUNT_CODE + "), Revenue (" + REVENUE_ACCOUNT_CODE + ") or VAT Output (" + VAT_ACCOUNT_CODE
                                + "). Post the credit by hand, then dismiss this.");
                return;
            }
            String memo = "Credit note " + number + " — " + invoice.getInvoiceNumber();
            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            if (subtotal.signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(revenueAccountId, memo, subtotal, null));
            if (vat.signum() > 0) lines.add(new CreateJournalEntryRequest.JournalLineRequest(vatAccountId, memo, vat, null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(arAccountId, memo, null, total));
            accountingFacade.postOnceOrRecord(tenantId, key, new CreateJournalEntryRequest(za.co.handyflow.platform.shared.BusinessTime.sastToday(), summary, number, "MANUAL", lines));
        } catch (Exception e) {
            accountingFacade.recordUnexpectedPostingFailure(tenantId, key, summary, e);
            log.error("[InsuranceBrokerage] Failed to post credit note journal invoice={} tenant={}: {}", invoice.getInvoiceNumber(), tenantId.getValue(), e.getMessage(), e);
        }
    }

    @Transactional(readOnly = true)
    public List<java.util.Map<String, Object>> bankAccounts(TenantId tenantId) {
        List<java.util.Map<String, Object>> out = new ArrayList<>();
        for (var b : accountingFacade.getBankAccounts(tenantId)) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
            m.put("id", b.id());
            m.put("name", (b.bankName() == null ? "" : b.bankName() + " · ") + b.accountName());
            m.put("linked", b.accountId() != null);
            out.add(m);
        }
        return out;
    }

    /** The payments recorded on this invoice, oldest first. Invoices paid before this was kept show none. */
    @Transactional(readOnly = true)
    public List<java.util.Map<String, Object>> payments(TenantId tenantId, UUID id) {
        findActive(tenantId, id);
        return jdbc.queryForList("SELECT id, amount, recorded_by AS \"recordedBy\", recorded_at AS \"recordedAt\" "
                + "FROM insbrok_commission_payments WHERE tenant_id = ? AND invoice_id = ? ORDER BY recorded_at, id",
                tenantId.getValue(), id);
    }

    private BigDecimal resolveCommissionRate(InsBrokPolicy policy, InsBrokClient client) {
        if (policy.getCommissionRatePct() != null) {
            return policy.getCommissionRatePct();
        }
        if (client.getDefaultCommissionRatePct() != null) {
            return client.getDefaultCommissionRatePct();
        }
        throw new IllegalStateException(
                "No commission rate is set on this policy or on client " + client.getClientName()
                        + " — set one before activating the policy (this is revenue-critical and was deliberately "
                        + "not defaulted to a guessed value, same guard CollAgencyTrustTransactionService already enforces)");
    }

    private void postCommissionRevenueJournal(TenantId tenantId, InsBrokCommissionInvoice invoice,
                                               BigDecimal subtotal, BigDecimal vatAmount) {
        if (seams != null && seams.skip(tenantId, "accounting", "insurancebrokerage:commission")) return;
        try {
            List<AccountResponse> accounts = accountingFacade.getAccounts(tenantId);
            UUID arAccountId = findAccountId(accounts, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountId(accounts, REVENUE_ACCOUNT_CODE);
            if (arAccountId == null || revenueAccountId == null) {
                log.warn("[InsuranceBrokerage] Chart of Accounts missing account {} or {} for tenant={} — commission invoice={} revenue not posted",
                        AR_ACCOUNT_CODE, REVENUE_ACCOUNT_CODE, tenantId.getValue(), invoice.getId());
                return;
            }
            boolean hasVat = vatAmount != null && vatAmount.compareTo(BigDecimal.ZERO) > 0;
            UUID vatAccountId = null;
            if (hasVat) {
                vatAccountId = findAccountId(accounts, VAT_ACCOUNT_CODE);
                if (vatAccountId == null) {
                    log.warn("[InsuranceBrokerage] Chart of Accounts missing VAT Output ({}) for tenant={} — commission invoice={} revenue not posted",
                            VAT_ACCOUNT_CODE, tenantId.getValue(), invoice.getId());
                    return;
                }
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    arAccountId, "Commission — " + invoice.getInvoiceNumber(), invoice.getTotal(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    revenueAccountId, "Commission revenue — " + invoice.getInvoiceNumber(), null, subtotal));
            if (hasVat) {
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                        vatAccountId, "VAT output — " + invoice.getInvoiceNumber(), null, vatAmount));
            }

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Commission — " + invoice.getInvoiceNumber(), invoice.getInvoiceNumber(),
                    "MANUAL", lines);

            // Finance patch F3/F4: posted once per business event, in its own transaction; a failure is queued in Accounting.
            JournalEntryResponse entry = accountingFacade.postOnceOrRecord(tenantId, PostingKeys.of("insurancebrokerage", "commission-invoice-issued", invoice.getId()), req);
        } catch (Exception e) {
            log.error("[InsuranceBrokerage] Failed to post GL journal for commission invoice={} tenant={}: {}",
                    invoice.getInvoiceNumber(), tenantId.getValue(), e.getMessage(), e);
        }
    }

    private UUID findAccountId(List<AccountResponse> accounts, String code) {
        return accounts.stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(AccountResponse::id)
                .findFirst()
                .orElse(null);
    }

    private InsBrokCommissionInvoice findActive(TenantId tenantId, UUID id) {
        InsBrokCommissionInvoice invoice = repository.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("InsBrokCommissionInvoice", id.toString()));
        access.requireClient(tenantId, invoice.getClientId());
        return invoice;
    }
}

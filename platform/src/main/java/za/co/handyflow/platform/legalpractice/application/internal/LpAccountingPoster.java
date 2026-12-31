package za.co.handyflow.platform.legalpractice.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest.JournalLineRequest;
import za.co.handyflow.platform.legalpractice.domain.model.LpInvoice;
import za.co.handyflow.platform.legalpractice.domain.model.LpInvoicePayment;
import za.co.handyflow.platform.legalpractice.domain.model.LpTrustTransaction;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What a legal invoice does to the firm's own ledger, under the rule of {@link LpPostingSettings}:
 * <ul>
 *   <li>issued: debit 1100 total, credit 4000 net, credit 2100 VAT</li>
 *   <li>paid by the client: debit the bank that received it, credit 1100</li>
 *   <li>paid from trust: debit the firm's business bank, credit 1100. The trust account itself is never in this ledger</li>
 *   <li>written off: debit 5230, credit 1100. The VAT is not touched</li>
 * </ul>
 * Each entry has the id of what happened as its key, so it is posted once. It is made after the business transaction has committed: an invoice or payment that is rolled back leaves no
 * journal. An entry that cannot be made goes to Accounting's posting problems, and {@link LpPostingService#catchUp} makes it when the cause is gone. Nothing is only logged.
 * <p>
 * An invoice issued under the old rule keeps it, so that its income is not counted twice: once the firm has switched, its later payments are not posted but shown for correction.
 */
@Slf4j
@Component
public class LpAccountingPoster {

    private static final String DEBTORS = "1100", INCOME = "4000", VAT = "2100", BAD_DEBTS = "5230", MODULE = "legalpractice";

    private final AccountingFacade accountingFacade;
    private final LpPostingSettings settings;
    private final TransactionTemplate apart;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;

    public LpAccountingPoster(AccountingFacade accountingFacade, LpPostingSettings settings, PlatformTransactionManager tm) {
        this.accountingFacade = accountingFacade;
        this.settings = settings;
        this.apart = tm == null ? null : new TransactionTemplate(tm);
        if (apart != null) apart.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** True for a firm without Accounting: nothing is posted, and no bank account is asked for. */
    public boolean accountingOff(TenantId firm) { return seams != null && seams.skip(firm, "accounting", "legalpractice:invoice"); }

    // ── What happened ────────────────────────────────────────────────────────────

    public void invoiceIssued(TenantId firm, LpInvoice i) {
        if (!onIssue(firm, i)) return;
        List<Line> lines = new ArrayList<>(List.of(Line.debit(DEBTORS, i.getTotalAmount()), Line.credit(INCOME, i.getSubtotal())));
        if (i.getVatAmount().signum() > 0) lines.add(Line.credit(VAT, i.getVatAmount()));
        later(firm, issuedKey(i.getId()), "Legal invoice issued: " + i.getInvoiceNumber(), i.getInvoiceNumber(), i.getIssueDate(), "INVOICE", null, false, lines);
    }

    public void paymentReceived(TenantId firm, LpInvoice i, LpInvoicePayment p) {
        if (onIssue(firm, i)) later(firm, paymentKey(p.getId()), "Payment received: " + i.getInvoiceNumber(), i.getInvoiceNumber(), p.getPaymentDate(), "PAYMENT", p.getBankAccountId(), true,
                List.of(Line.credit(DEBTORS, p.getAmount())));
        else theOldWay(firm, i, p.getId(), p.getAmount());
    }

    public void paidFromTrust(TenantId firm, LpInvoice i, LpTrustTransaction t) {
        if (onIssue(firm, i)) later(firm, trustKey(t.getId()), "Paid from trust: " + i.getInvoiceNumber(), i.getInvoiceNumber(), t.getTransactionDate(), "PAYMENT",
                settings.of(firm).businessBankAccountId(), true, List.of(Line.credit(DEBTORS, t.getAmount())));
        else theOldWay(firm, i, t.getId(), t.getAmount());
    }

    public void writtenOff(TenantId firm, LpInvoice i) {
        if (onIssue(firm, i)) later(firm, writeOffKey(i.getId()), "Legal invoice written off: " + i.getInvoiceNumber(), i.getInvoiceNumber(), i.getWrittenOffOn(), "ADJUSTMENT", null, false,
                List.of(Line.debit(BAD_DEBTS, i.getOutstandingBalance()), Line.credit(DEBTORS, i.getOutstandingBalance())));
    }

    static String issuedKey(UUID id) { return PostingKeys.of(MODULE, "invoice-issued", id); }
    static String paymentKey(UUID id) { return PostingKeys.of(MODULE, "payment-received", id); }
    static String trustKey(UUID id) { return PostingKeys.of(MODULE, "trust-transfer", id); }
    static String writeOffKey(UUID id) { return PostingKeys.of(MODULE, "invoice-written-off", id); }

    // ── Posting ──────────────────────────────────────────────────────────────────

    private record Line(String account, BigDecimal debit, BigDecimal credit) {
        static Line debit(String account, BigDecimal amount) { return new Line(account, amount, null); }
        static Line credit(String account, BigDecimal amount) { return new Line(account, null, amount); }
    }

    /** Both the firm and this invoice follow the new entries. */
    private boolean onIssue(TenantId firm, LpInvoice i) {
        return LpPostingSettings.ISSUE.equals(i.getPostingRule()) && LpPostingSettings.ISSUE.equals(settings.of(firm).rule());
    }

    /**
     * The entry that firms have had so far, for one that has not chosen yet: debtors against income for the money received. It is wrong; it stays the same until the firm switches, and
     * then stops. The key is the payment's own id, so that at least it is not posted twice.
     */
    private void theOldWay(TenantId firm, LpInvoice i, UUID id, BigDecimal amount) {
        if (!LpPostingSettings.OLD.equals(settings.of(firm).rule())) return;
        BigDecimal vat = i.getVatType() == null || i.getVatAmount().signum() == 0 ? BigDecimal.ZERO : vatIn(i, i.getAmountPaid()).subtract(vatIn(i, i.getAmountPaid().subtract(amount)));
        List<Line> lines = new ArrayList<>(List.of(Line.debit(DEBTORS, amount), Line.credit(INCOME, amount.subtract(vat))));
        if (vat.signum() > 0) lines.add(Line.credit(VAT, vat));
        later(firm, PostingKeys.of(MODULE, "payment-revenue", id), "Legal fees — " + i.getInvoiceNumber(), i.getInvoiceNumber(), LocalDate.now(), "MANUAL", null, false, lines);
    }

    private static BigDecimal vatIn(LpInvoice i, BigDecimal paid) {
        return i.getVatAmount().multiply(paid.min(i.getTotalAmount())).divide(i.getTotalAmount(), 2, java.math.RoundingMode.HALF_UP);
    }

    private void later(TenantId firm, String key, String what, String reference, LocalDate day, String type, UUID bank, boolean toBank, List<Line> lines) {
        if (accountingOff(firm)) return;
        Runnable post = () -> post(firm, key, what, reference, day, type, bank, toBank, lines);
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { post.run(); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { post.run(); }
        });
    }

    /** Never throws: the invoice or payment stands, whatever happens to its journal. */
    private void post(TenantId firm, String key, String what, String reference, LocalDate day, String type, UUID bank, boolean toBank, List<Line> lines) {
        try {
            // In a transaction of its own that ends here: the first call makes the standard chart of accounts, and the posting that follows must see it.
            List<AccountResponse> accounts = apart.execute(s -> accountingFacade.getAccounts(firm));
            Optional<UUID> gl = bank == null ? Optional.empty() : apart.execute(s -> accountingFacade.resolveBankAccountGL(firm, bank));
            List<JournalLineRequest> out = new ArrayList<>();
            if (toBank) {
                if (gl.isEmpty()) {
                    accountingFacade.recordPostingFailure(firm, key, what, bank == null ? "The payment has no bank account"
                            : "The bank account is closed or not linked to a ledger account. Link it in Accounting, then press \"Post what is missing\" under Legal Practice, Invoices, Ledger");
                    return;
                }
                out.add(new JournalLineRequest(gl.get(), what, lines.stream().map(Line::credit).reduce(BigDecimal.ZERO, BigDecimal::add), null));
            }
            for (Line l : lines) {
                UUID account = accounts.stream().filter(a -> l.account().equals(a.accountCode())).map(AccountResponse::id).findFirst().orElse(null);
                if (account == null) {
                    accountingFacade.recordPostingFailure(firm, key, what, "The chart of accounts has no active account " + l.account()
                            + ". Add it, then press \"Post what is missing\" under Legal Practice, Invoices, Ledger");
                    return;
                }
                out.add(new JournalLineRequest(account, what, l.debit(), l.credit()));
            }
            accountingFacade.postOnceOrRecord(firm, key, new CreateJournalEntryRequest(day, what, reference, type, out));
        } catch (Exception e) {
            // Kept beside the failure that postOnceOrRecord may have queued already.
            accountingFacade.recordUnexpectedPostingFailure(firm, key, what, e);
            log.error("[LegalPractice] Not posted key={} tenant={}: {}", key, firm, e.getMessage(), e);
        }
    }
}

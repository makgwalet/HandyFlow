package za.co.handyflow.platform.legalpractice.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.dto.BankAccountResponse;
import za.co.handyflow.platform.legalpractice.domain.model.LpInvoice;
import za.co.handyflow.platform.legalpractice.domain.repository.LpInvoicePaymentRepository;
import za.co.handyflow.platform.legalpractice.domain.repository.LpInvoiceRepository;
import za.co.handyflow.platform.legalpractice.domain.repository.LpTrustTransactionRepository;
import za.co.handyflow.platform.legalpractice.dto.PostingDtos.BankOption;
import za.co.handyflow.platform.legalpractice.dto.PostingDtos.Posting;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Switches a firm to the right ledger entries, and posts what is missing. */
@Slf4j
@Service
@RequiredArgsConstructor
public class LpPostingService {

    /** An unpaid invoice has no old entry, and one that was sent while the firm posted nothing has none at all. So their income cannot be counted twice. */
    private static final String NEVER_POSTED = "(posting_rule = 'NONE' OR posting_rule = 'OLD' AND status = 'SENT' AND amount_paid = 0)";

    private final LpPostingSettings settings;
    private final LpAccountingPoster poster;
    private final AccountingFacade accounting;
    private final LpInvoiceRepository invoices;
    private final LpInvoicePaymentRepository payments;
    private final LpTrustTransactionRepository trust;
    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Posting get(TenantId firm) {
        var now = settings.of(firm);
        boolean on = !poster.accountingOff(firm);
        List<BankOption> banks = on ? accounting.getBankAccounts(firm).stream().filter(BankAccountResponse::active).map(b -> new BankOption(b.id(), label(b), b.accountId() != null)).toList() : List.of();
        long waiting = on && LpPostingSettings.ISSUE.equals(now.rule()) ? missing(firm).size() + count(firm, NEVER_POSTED) : 0;
        return new Posting(now.rule(), on, now.businessBankAccountId(), banks, waiting, count(firm, "posting_rule = 'OLD' AND amount_paid > 0"));
    }

    private long count(TenantId firm, String which) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM lp_invoices WHERE tenant_id = ? AND " + which, Long.class, firm.getValue());
        return n == null ? 0 : n;
    }

    /**
     * ISSUE: from now on, and also for invoices that were sent and have no old entry: unpaid ones, and those sent while nothing was posted. Their entries are made at once.
     * NONE: nothing more is posted. The old entries never come back.
     */
    @Transactional
    public void change(TenantId firm, String rule, UUID businessBankAccountId, UUID by, String byName) {
        var before = settings.of(firm);
        if (LpPostingSettings.NONE.equals(rule)) {
            settings.change(firm, rule, before.businessBankAccountId(), by, byName);
        } else if (LpPostingSettings.ISSUE.equals(rule)) {
            if (!poster.accountingOff(firm)) {
                if (businessBankAccountId == null) throw refuse("Choose the firm's business bank account. Money drawn from trust for an invoice arrives there.", "BUSINESS_BANK_REQUIRED");
                if (requireBank(firm, businessBankAccountId).accountId() == null)
                    throw refuse("That bank account is not linked to a ledger account yet. Link it in Accounting first.", "BANK_NOT_LINKED");
            }
            settings.change(firm, rule, businessBankAccountId, by, byName);
            postMissing(firm);
        } else throw refuse("Choose ISSUE or NONE.", "POSTING_RULE");
        // An old entry that failed earlier must not come in through "Retry". The report of wrong entries counts it as not posted.
        accounting.dismissKind(firm, "legalpractice", "payment-revenue", "Legal Practice no longer posts income when an invoice is paid", by);
        log.warn("[LegalPractice] Ledger rule {} -> {} tenant={} by={}", before.rule(), rule, firm, by);
    }

    /** Makes the entries that should be there and are not: after a missing account was added, or a closed period was opened. Safe to repeat. */
    @Transactional
    public int catchUp(TenantId firm) {
        if (poster.accountingOff(firm) || !LpPostingSettings.ISSUE.equals(settings.of(firm).rule())) return 0;
        return postMissing(firm);
    }

    private int postMissing(TenantId firm) {
        int taken = jdbc.update("UPDATE lp_invoices SET posting_rule = 'ISSUE', updated_at = now(), version = version + 1 WHERE tenant_id = ? AND " + NEVER_POSTED, firm.getValue());
        if (taken > 0) log.info("[LegalPractice] {} issued invoices follow the new ledger entries tenant={}", taken, firm);
        if (poster.accountingOff(firm)) return 0;
        List<Missing> todo = missing(firm);
        for (Missing m : todo) {
            LpInvoice i = invoices.findActiveById(firm, m.invoiceId()).orElseThrow();
            switch (m.what()) {
                case "ISSUED" -> poster.invoiceIssued(firm, i);
                case "PAID" -> poster.paymentReceived(firm, i, payments.findById(m.id()).orElseThrow());
                case "TRUST" -> poster.paidFromTrust(firm, i, trust.findById(m.id()).orElseThrow());
                default -> poster.writtenOff(firm, i);
            }
        }
        return todo.size();
    }

    private record Missing(String what, UUID invoiceId, UUID id, String key) {}

    /** In the order things happened for each invoice. An entry that a person reversed, or whose posting problem a person closed, is not made again. */
    private List<Missing> missing(TenantId firm) {
        Set<String> there = accounting.settledKeys(firm, "legalpractice");
        List<Missing> should = jdbc.query("""
                WITH i AS (SELECT id, status, issue_date, total_amount - amount_paid AS left_over FROM lp_invoices WHERE tenant_id = ? AND posting_rule = 'ISSUE')
                SELECT 'ISSUED', i.id, i.id, 1 AS step, i.issue_date AS day FROM i
                UNION ALL SELECT 'PAID', p.invoice_id, p.id, 2, i.issue_date FROM lp_invoice_payments p JOIN i ON i.id = p.invoice_id WHERE p.tenant_id = ?
                UNION ALL SELECT 'TRUST', t.invoice_id, t.id, 2, i.issue_date FROM lp_trust_transactions t JOIN i ON i.id = t.invoice_id WHERE t.tenant_id = ? AND t.transaction_type = 'TRANSFER_TO_BUSINESS'
                UNION ALL SELECT 'WRITTEN_OFF', i.id, i.id, 3, i.issue_date FROM i WHERE i.status = 'WRITTEN_OFF' AND i.left_over > 0
                ORDER BY day, 2, step""", (rs, n) -> {
            String what = rs.getString(1);
            UUID id = rs.getObject(3, UUID.class);
            return new Missing(what, rs.getObject(2, UUID.class), id, switch (what) {
                case "ISSUED" -> LpAccountingPoster.issuedKey(id);
                case "PAID" -> LpAccountingPoster.paymentKey(id);
                case "TRUST" -> LpAccountingPoster.trustKey(id);
                default -> LpAccountingPoster.writeOffKey(id);
            });
        }, firm.getValue(), firm.getValue(), firm.getValue());
        return should.stream().filter(m -> !there.contains(m.key())).toList();
    }

    /** One of the firm's open bank accounts, and not the trust account: money for the firm never goes there, and trust money never comes from there. */
    BankAccountResponse requireBank(TenantId firm, UUID id) {
        BankAccountResponse b = accounting.getBankAccounts(firm).stream().filter(x -> x.active() && x.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("BankAccount", id.toString()));
        List<String> trustNumber = jdbc.queryForList("SELECT trust_account_number FROM lp_profiles WHERE tenant_id = ? AND trust_account_number IS NOT NULL", String.class, firm.getValue());
        if (trustNumber.stream().anyMatch(n -> !digits(n).isEmpty() && digits(n).equals(digits(b.accountNumber()))))
            throw refuse("That is the firm's trust account. Choose a business bank account.", "TRUST_ACCOUNT");
        return b;
    }

    /** Asked for wherever the firm can answer. Always once its ledger follows issued invoices: without a bank account the payment cannot be posted. */
    boolean bankRequired(TenantId firm) {
        return !poster.accountingOff(firm) && (LpPostingSettings.ISSUE.equals(settings.of(firm).rule()) || accounting.getBankAccounts(firm).stream().anyMatch(BankAccountResponse::active));
    }

    private static String digits(String s) { return s == null ? "" : s.replaceAll("\\D", ""); }

    private static String label(BankAccountResponse b) {
        String n = b.accountNumber() == null ? "" : b.accountNumber().trim();
        return b.bankName() + ", " + b.accountName() + (n.isEmpty() ? "" : " (…" + n.substring(Math.max(0, n.length() - 4)) + ")");
    }

    private static HandyFlowException refuse(String message, String code) { return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code); }
}

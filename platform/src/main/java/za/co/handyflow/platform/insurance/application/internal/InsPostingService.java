package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest.JournalLineRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.insurance.domain.model.PostingRules;
import za.co.handyflow.platform.insurance.domain.model.PrepaymentRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Posts a premium payment to Accounts when it is marked paid: debit the insurance expense account, credit the bank account, once per
 * payment. Off until an administrator chooses both accounts. A failed posting never undoes the payment record; it is kept on the
 * payment (and in Accounting's posting-problems queue) so it can be tried again.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InsPostingService {

    public record Config(boolean postToAccounts, UUID expenseAccountId, UUID bankAccountId, boolean spreadPremiums, UUID prepaidAccountId) {}
    public record ConfigRequest(boolean postToAccounts, UUID expenseAccountId, UUID bankAccountId, boolean spreadPremiums, UUID prepaidAccountId) {}
    public record AccountOption(UUID id, String code, String name) {}
    public record BankOption(UUID id, String name) {}
    public record Options(Config current, List<AccountOption> expenseAccounts, List<BankOption> bankAccounts, List<AccountOption> assetAccounts) {}

    private final JdbcTemplate jdbc;
    private final AccountingFacade accounting;

    private static String cut(String s, int n) { return s == null ? null : s.length() <= n ? s : s.substring(0, n); }
    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "INSURANCE_POSTING_INVALID"); }

    @Transactional(readOnly = true)
    public Config config(TenantId t) {
        return jdbc.query("SELECT post_to_accounts, expense_account_id, bank_account_id, spread_premiums, prepaid_account_id FROM ins_settings WHERE tenant_id = ?",
                rs -> rs.next() ? new Config(rs.getBoolean(1), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getBoolean(4), rs.getObject(5, UUID.class)) : new Config(false, null, null, false, null), t.getValue());
    }

    private List<AccountOption> expenseAccounts(TenantId t) {
        return accounting.getAccounts(t).stream().filter(a -> "EXPENSE".equals(a.accountType()))
                .map(a -> new AccountOption(a.id(), a.accountCode(), a.accountName())).toList();
    }

    private List<AccountOption> assetAccounts(TenantId t) {
        return accounting.getAccounts(t).stream().filter(a -> "ASSET".equals(a.accountType()))
                .map(a -> new AccountOption(a.id(), a.accountCode(), a.accountName())).toList();
    }

    /** Bank accounts that are linked to the ledger; one that is not could not be posted to. */
    private List<BankOption> bankAccounts(TenantId t) {
        return accounting.getBankAccounts(t).stream().filter(b -> b.active() && b.accountId() != null)
                .map(b -> new BankOption(b.id(), (b.bankName() == null ? "" : b.bankName() + " ") + (b.accountName() == null ? "" : b.accountName()))).toList();
    }

    @Transactional(readOnly = true)
    public Options options(TenantId t) { return new Options(config(t), expenseAccounts(t), bankAccounts(t), assetAccounts(t)); }

    @Transactional
    public Config save(TenantId t, ConfigRequest r) {
        String problem = PostingRules.configProblem(r.postToAccounts(), r.expenseAccountId(), r.bankAccountId());
        if (problem == null) problem = PrepaymentRules.configProblem(r.spreadPremiums(), r.postToAccounts(), r.prepaidAccountId());
        if (problem != null) throw bad(problem);
        if (r.prepaidAccountId() != null && assetAccounts(t).stream().noneMatch(a -> a.id().equals(r.prepaidAccountId()))) throw bad("That is not an asset account in your Accounts");
        if (r.expenseAccountId() != null && expenseAccounts(t).stream().noneMatch(a -> a.id().equals(r.expenseAccountId()))) throw bad("That is not an expense account in your Accounts");
        if (r.bankAccountId() != null && bankAccounts(t).stream().noneMatch(b -> b.id().equals(r.bankAccountId()))) throw bad("That bank account is not in use or is not linked to your Accounts");
        jdbc.update("""
                INSERT INTO ins_settings (tenant_id, post_to_accounts, expense_account_id, bank_account_id, spread_premiums, prepaid_account_id, updated_at) VALUES (?,?,?,?,?,?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET post_to_accounts = EXCLUDED.post_to_accounts, expense_account_id = EXCLUDED.expense_account_id,
                    bank_account_id = EXCLUDED.bank_account_id, spread_premiums = EXCLUDED.spread_premiums, prepaid_account_id = EXCLUDED.prepaid_account_id, updated_at = now()
                """, t.getValue(), r.postToAccounts(), r.expenseAccountId(), r.bankAccountId(), r.spreadPremiums(), r.prepaidAccountId());
        return config(t);
    }

    private record Paid(LocalDate dueDate, LocalDate paidOn, BigDecimal paidAmount, String reference, String policyNumber, String insurer, String posting, LocalDate coverTo) {}

    private Paid paid(TenantId t, UUID id) {
        Paid p = jdbc.query("""
                SELECT i.due_date, i.paid_on, i.paid_amount, i.reference, p.policy_number, p.insurer_name, i.posting_status,
                       COALESCE((SELECT min(n.due_date) FROM ins_premium_instalments n WHERE n.policy_id = i.policy_id AND n.due_date > i.due_date AND n.status <> 'CANCELLED'), p.expiry_date + 1)
                FROM ins_premium_instalments i JOIN ins_policies p ON p.id = i.policy_id WHERE i.tenant_id = ? AND i.id = ? AND i.status = 'PAID'
                """, rs -> rs.next() ? new Paid(rs.getObject(1, LocalDate.class), rs.getObject(2, LocalDate.class), rs.getBigDecimal(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getObject(8, LocalDate.class)) : null,
                t.getValue(), id);
        if (p == null) throw new ResourceNotFoundException("InsPremiumInstalment", id.toString());
        return p;
    }

    private void note(TenantId t, UUID id, String status, String number, String text) {
        jdbc.update("UPDATE ins_premium_instalments SET posting_status = ?, journal_number = ?, posting_note = ? WHERE tenant_id = ? AND id = ?", status, number, cut(text, 500), t.getValue(), id);
    }

    /** Called right after a payment is marked paid. Does nothing when posting is off. Never throws: a problem is kept on the payment. */
    public void postIfOn(TenantId t, UUID instalmentId) {
        Config c = config(t);
        if (!c.postToAccounts()) return;
        post(t, instalmentId, c);
    }

    private void post(TenantId t, UUID id, Config c) {
        Paid p = paid(t, id);
        if (!PostingRules.worthPosting(p.paidAmount())) return;
        try {
            UUID bankGl = accounting.resolveBankAccountGL(t, c.bankAccountId()).orElse(null);
            if (bankGl == null) { note(t, id, PostingRules.FAILED, null, "The bank account chosen in Settings is not linked to your Accounts. Choose another, then post this payment again."); return; }
            String description = PostingRules.description(p.policyNumber(), p.insurer(), p.dueDate());
            int months = PrepaymentRules.months(p.dueDate(), p.coverTo());
            boolean spread = c.spreadPremiums() && c.prepaidAccountId() != null && PrepaymentRules.worthSpreading(months, p.paidAmount());
            List<JournalLineRequest> lines = List.of(
                    new JournalLineRequest(spread ? c.prepaidAccountId() : c.expenseAccountId(), description + (spread ? " (prepaid)" : ""), p.paidAmount(), null),
                    new JournalLineRequest(bankGl, description, null, p.paidAmount()));
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(p.paidOn(), description, p.reference() != null ? p.reference() : p.policyNumber(), "MANUAL", lines);
            JournalEntryResponse j = accounting.postOnceOrRecord(t, PostingKeys.of("insurance", "premium-paid", id), req);
            String status = PostingRules.statusOf(j.status());
            note(t, id, status, j.entryNumber(), PostingRules.POSTED.equals(status) ? null : "Journal " + j.entryNumber() + " is made but not posted yet. Post it in Accounting.");
            if (spread) {
                for (PrepaymentRules.Part part : PrepaymentRules.parts(p.paidAmount(), p.dueDate(), months, p.paidOn())) {
                    jdbc.update("INSERT INTO ins_premium_releases (id, tenant_id, instalment_id, release_month, release_date, amount) VALUES (?,?,?,?,?,?) ON CONFLICT (instalment_id, release_month) DO NOTHING",
                            UUID.randomUUID(), t.getValue(), id, part.month(), part.date(), part.amount());
                }
            }
        } catch (RuntimeException e) {
            log.warn("[Insurance] Could not post premium payment {} for tenant {}: {}", id, t.getValue(), e.getMessage());
            note(t, id, PostingRules.FAILED, null, "Could not post to Accounts: " + (e.getMessage() == null ? "unknown problem" : e.getMessage()) + ". It is also in Accounting's posting problems.");
        }
    }

    /** Try again for a payment that is marked paid but not in Accounts. */
    @Transactional
    public void retry(TenantId t, UUID id) {
        Paid p = paid(t, id);
        Config c = config(t);
        String problem = PostingRules.retryProblem(c.postToAccounts(), "PAID", p.posting());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "INSURANCE_POSTING_STATE");
        post(t, id, c);
    }

    /** Before a payment is put back as unpaid: a journal still in Accounts has to be reversed there first. */
    @Transactional(readOnly = true)
    public void requireUnpayable(TenantId t, UUID id, String postingStatus, String journalNumber) {
        if (postingStatus == null) return;
        Integer released = jdbc.queryForObject("SELECT count(*) FROM ins_premium_releases WHERE tenant_id = ? AND instalment_id = ? AND status = 'POSTED'", Integer.class, t.getValue(), id);
        String spreadProblem = PrepaymentRules.unpayProblem(released == null ? 0 : released);
        if (spreadProblem != null) throw new HandyFlowException(spreadProblem, HttpStatus.CONFLICT, "INSURANCE_POSTED_TO_ACCOUNTS");
        boolean live = accounting.findPostedEntry(t, PostingKeys.of("insurance", "premium-paid", id)).isPresent();
        String problem = PostingRules.unpayProblem(postingStatus, journalNumber, live);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "INSURANCE_POSTED_TO_ACCOUNTS");
    }

    /** After a payment is put back as unpaid: parts not yet released are dropped (a new payment makes new ones). */
    @Transactional
    public void forgetReleases(TenantId t, UUID id) {
        jdbc.update("DELETE FROM ins_premium_releases WHERE tenant_id = ? AND instalment_id = ? AND status <> 'POSTED'", t.getValue(), id);
    }
}

package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.domain.model.AccAccount;
import za.co.handyflow.platform.accounting.domain.model.AccBankAccount;
import za.co.handyflow.platform.accounting.domain.repository.AccAccountRepository;
import za.co.handyflow.platform.accounting.domain.repository.AccBankAccountRepository;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules.Sums;
import za.co.handyflow.platform.accounting.domain.rules.DashboardRules;
import za.co.handyflow.platform.accounting.dto.DashboardPositionResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The dashboard's headline figures, all read from the posted ledger as at today's business date rather than from invoices
 * or the bank statement: profit for the financial year so far (a loss stays negative), what customers owe (1100), VAT
 * owed (2100 less 1300), the ledger balance of each bank account's linked account, journals waiting for a second person
 * to post, and postings that failed.
 */
@Service
@RequiredArgsConstructor
public class DashboardService {

    static final String RECEIVABLE = "1100", VAT_OUTPUT = "2100", VAT_INPUT = "1300";

    static final String DRAFT_COUNT = """
            SELECT COUNT(*) FROM acc_journal_entries
             WHERE tenant_id = ? AND status = 'DRAFT' AND deleted_at IS NULL""";

    private final AccAccountRepository accounts;
    private final AccBankAccountRepository bankAccounts;
    private final LedgerAggregates aggregates;
    private final AccountingClock clock;
    private final AccountingSettings settings;
    private final LedgerPostingService ledgerPosting;
    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public DashboardPositionResponse position(TenantId tenantId) {
        UUID tenant = tenantId.getValue();
        LocalDate today = clock.today(tenantId);
        LocalDate yearStart = settings.financialYearStart(tenantId, today);

        List<AccAccount> all = accounts.findAllIncludingInactive(tenantId);
        Map<UUID, Sums> sinceYearStart = aggregates.sumsByAccount(tenant, yearStart, today);
        Map<UUID, Sums> everything = aggregates.sumsByAccount(tenant, LedgerAggregates.BEGINNING, today);

        List<DashboardRules.Acct> profitAccounts = new ArrayList<>();
        Map<String, BigDecimal> byCode = new java.util.HashMap<>();
        Map<UUID, BigDecimal> balanceById = new java.util.HashMap<>();
        for (AccAccount a : all) {
            Sums y = sinceYearStart.get(a.getId());
            profitAccounts.add(new DashboardRules.Acct(a.getId(), a.getAccountType(), BigDecimal.ZERO,
                    y == null ? null : y.debit(), y == null ? null : y.credit()));
            Sums s = everything.get(a.getId());
            BigDecimal balance = DashboardRules.balance(new DashboardRules.Acct(a.getId(), a.getAccountType(), a.getOpeningBalance(),
                    s == null ? null : s.debit(), s == null ? null : s.credit()));
            byCode.put(a.getAccountCode(), balance);
            balanceById.put(a.getId(), balance);
        }

        List<DashboardPositionResponse.BankBalance> banks = new ArrayList<>();
        BigDecimal bankTotal = BigDecimal.ZERO;
        for (AccBankAccount b : bankAccounts.findAllActive(tenantId)) {
            BigDecimal bal = b.getAccountId() == null ? BigDecimal.ZERO : balanceById.getOrDefault(b.getAccountId(), BigDecimal.ZERO);
            banks.add(new DashboardPositionResponse.BankBalance(b.getId(), b.getAccountName(), bal));
            bankTotal = bankTotal.add(bal);
        }

        Long drafts = jdbc.queryForObject(DRAFT_COUNT, Long.class, tenant);
        return new DashboardPositionResponse(today, yearStart,
                DashboardRules.netProfit(profitAccounts),
                DashboardRules.receivable(byCode.get(RECEIVABLE)),
                DashboardRules.vatPayable(byCode.get(VAT_OUTPUT), byCode.get(VAT_INPUT)),
                bankTotal, banks, drafts == null ? 0 : drafts, ledgerPosting.openCount(tenantId));
    }
}

package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.domain.model.AccAccount;
import za.co.handyflow.platform.accounting.domain.repository.AccAccountRepository;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules.Sums;
import za.co.handyflow.platform.accounting.domain.rules.FinancialYearRules;
import za.co.handyflow.platform.accounting.domain.rules.LedgerReportRules;
import za.co.handyflow.platform.accounting.domain.rules.PositionReportRules;
import za.co.handyflow.platform.accounting.dto.AccountDrillDownResponse.DrillDownLine;
import za.co.handyflow.platform.accounting.dto.GeneralLedgerResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * The general ledger of one account. For a balance-sheet account what was brought forward is the opening balance plus every
 * posting dated before the report starts. For an income or expense account it is only this financial year's postings before
 * the report starts, and where the report crosses a year end a "Transferred to retained earnings" row starts the next year
 * from nothing (no journal is posted for it). Either way the closing balance is the figure the Trial Balance and Balance
 * Sheet show for the account on the last day, for the year it is in. A switched-off account can still be reported on.
 */
@Service
@RequiredArgsConstructor
public class GeneralLedgerService {

    private final AccAccountRepository accounts;
    private final LedgerAggregates aggregates;
    // Where the financial year starts. Without it (a plain `new`) the year starts in January.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AccountingSettings settings;

    @Transactional(readOnly = true)
    public GeneralLedgerResponse report(TenantId tenantId, String accountCode, LocalDate from, LocalDate to) {
        String problem = LedgerReportRules.problem(from, to);
        if (problem != null) throw new IllegalArgumentException(problem);
        AccAccount account = accounts.findByTenantAndCode(tenantId, accountCode == null ? "" : accountCode.trim())
                .orElseThrow(() -> new ResourceNotFoundException("Account", String.valueOf(accountCode)));

        // Balance-sheet accounts bring forward everything since the business started. Income and expense accounts bring forward
        // only this financial year's movements before the report starts: earlier years' profit sits in retained earnings.
        boolean profitAndLoss = PositionReportRules.isProfitAndLoss(account.getAccountType());
        int startMonth = settings != null ? settings.financialYearStartMonth(tenantId) : FinancialYearRules.DEFAULT_START_MONTH;
        LocalDate yearStart = FinancialYearRules.startOf(from, startMonth);
        BigDecimal broughtForward = profitAndLoss || account.getOpeningBalance() == null ? BigDecimal.ZERO : account.getOpeningBalance();
        if (!profitAndLoss || yearStart.isBefore(from)) {
            Sums before = aggregates.sumsByAccount(tenantId.getValue(), profitAndLoss ? yearStart : LedgerAggregates.BEGINNING, from.minusDays(1)).get(account.getId());
            if (before != null) {
                broughtForward = broughtForward.add(before.debit() == null ? BigDecimal.ZERO : before.debit())
                        .subtract(before.credit() == null ? BigDecimal.ZERO : before.credit());
            }
        }

        List<DrillDownLine> found = aggregates.accountLinesLimited(tenantId.getValue(), account.getId(), from, to, LedgerReportRules.MAX_LINES + 1);
        if (found.size() > LedgerReportRules.MAX_LINES)
            throw new IllegalArgumentException("This account has more than " + LedgerReportRules.MAX_LINES + " postings in that period. Choose a shorter period");
        List<LocalDate> yearEnds = profitAndLoss ? LedgerReportRules.yearEndsWithin(from, to, startMonth) : List.of();
        LedgerReportRules.Result r = LedgerReportRules.build(broughtForward, found.stream()
                .map(l -> new LedgerReportRules.Line(l.journalEntryId(), l.entryNumber(), l.entryDate(), l.entryDescription(),
                        l.lineDescription(), l.debitAmount(), l.creditAmount())).toList(), yearEnds);

        return new GeneralLedgerResponse(account.getAccountCode(), account.getAccountName(), account.getAccountType(), account.isActive(),
                from, to, r.broughtForward(),
                r.rows().stream().map(row -> new GeneralLedgerResponse.Line(row.line().entryId(), row.line().entryNumber(), row.line().date(),
                        row.line().description(), row.line().lineDescription(), row.line().debit(), row.line().credit(), row.balance())).toList(),
                r.totalDebit(), r.totalCredit(), r.closing());
    }
}

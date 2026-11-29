package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.domain.model.AccAccount;
import za.co.handyflow.platform.accounting.domain.model.AccBankAccount;
import za.co.handyflow.platform.accounting.domain.repository.*;
import za.co.handyflow.platform.accounting.domain.rules.BankOpeningRules;
import za.co.handyflow.platform.accounting.domain.rules.TakeOnRules;
import za.co.handyflow.platform.accounting.dto.*;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Starting the books for a business that already traded (audit finding 1.5): the financial year, one balanced opening
 * journal on the go-live date, and each bank account's opening statement balance. The checks are in the rule classes.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountingSetupService {

    private final AccountingSettings settings;
    private final AccountingService accountingService;
    private final AccAccountRepository accountRepo;
    private final AccJournalEntryRepository journalRepo;
    private final AccBankAccountRepository bankAccountRepo;
    private final AccBankTransactionRepository txRepo;
    private final AccBankReconciliationRepository recRepo;
    private final PeriodLockService periodLock;
    private final BusinessCalendar calendar;

    private static String takeOnKey(TenantId tenantId) {
        return PostingKeys.of("accounting", "take-on", tenantId.getValue());
    }

    private boolean takeOnDone(TenantId tenantId) {
        return journalRepo.findLiveBySourceKey(tenantId, takeOnKey(tenantId)).isPresent();
    }

    private LocalDate today(TenantId tenantId) {
        return BusinessCalendar.todayOf(calendar, tenantId);
    }

    @Transactional(readOnly = true)
    public AccountingSetupResponse get(TenantId tenantId) {
        List<AccountingSetupResponse.BankOpening> banks = bankAccountRepo.findAllActive(tenantId).stream().map(b -> {
            LocalDate signedOff = recRepo.signedOffThrough(tenantId, b.getId());
            String reason = signedOff != null ? "Signed off through " + signedOff
                    : txRepo.countByBankAccount(tenantId, b.getId()) > 0 ? "Statement lines already added" : null;
            return new AccountingSetupResponse.BankOpening(b.getId(), b.getAccountName(),
                    b.getOpeningBalance(), b.getOpeningBalanceDate(), reason != null, reason);
        }).toList();
        return new AccountingSetupResponse(settings.financialYearStartMonth(tenantId),
                settings.financialYearStart(tenantId, today(tenantId)), settings.goLiveDate(tenantId),
                takeOnDone(tenantId), banks);
    }

    @Transactional
    public void setFinancialYear(TenantId tenantId, int startMonth, UUID userId) {
        settings.setFinancialYearStartMonth(tenantId, startMonth, userId);
        log.info("Financial year start month set to {} tenant={}", startMonth, tenantId);
    }

    @Transactional
    public JournalEntryResponse takeOn(TenantId tenantId, TakeOnRequest req, UUID userId) {
        List<TakeOnRules.Line> lines = req.lines() == null ? List.of() : req.lines().stream()
                .map(l -> new TakeOnRules.Line(l.accountId(), l.debitAmount(), l.creditAmount())).toList();
        Set<UUID> usable = new HashSet<>();
        for (AccAccount a : accountRepo.findAllActive(tenantId)) usable.add(a.getId());

        String problem = TakeOnRules.problem(req.goLiveDate(), today(tenantId), lines, usable, takeOnDone(tenantId),
                journalRepo.findEarliestEntryDate(tenantId), periodLock.lockedThrough(tenantId));
        if (problem != null) throw new IllegalArgumentException(problem);

        List<CreateJournalEntryRequest.JournalLineRequest> journalLines = req.lines().stream()
                .map(l -> new CreateJournalEntryRequest.JournalLineRequest(l.accountId(), "Opening balance",
                        zeroIfNull(l.debitAmount()), zeroIfNull(l.creditAmount()))).toList();
        JournalEntryResponse posted = accountingService.postOnce(tenantId, takeOnKey(tenantId),
                new CreateJournalEntryRequest(req.goLiveDate(), "Opening balances (take-on)", "TAKE-ON", "ADJUSTMENT", journalLines));
        settings.setGoLiveDate(tenantId, req.goLiveDate(), userId);
        log.info("Opening balances loaded as at {} journal={} tenant={}", req.goLiveDate(), posted.entryNumber(), tenantId);
        return posted;
    }

    @Transactional
    public AccountingSetupResponse setBankOpening(TenantId tenantId, UUID bankAccountId, BankOpeningBalanceRequest req) {
        AccBankAccount bank = bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        String problem = BankOpeningRules.problem(req.amount(), txRepo.countByBankAccount(tenantId, bankAccountId) > 0,
                recRepo.signedOffThrough(tenantId, bankAccountId));
        if (problem != null) throw new IllegalArgumentException(problem);
        LocalDate asAt = req.asAt() != null ? req.asAt() : settings.goLiveDate(tenantId);
        bank.setOpening(req.amount(), asAt);
        bankAccountRepo.save(bank);
        log.info("Opening balance of bank account {} set to {} as at {} tenant={}", bankAccountId, req.amount(), asAt, tenantId);
        return get(tenantId);
    }

    private static BigDecimal zeroIfNull(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}

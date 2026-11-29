package za.co.handyflow.platform.accounting.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What the set-up screen shows: the financial year, the go-live date, whether the take-on is done, and each bank's opening balance. */
public record AccountingSetupResponse(
        int financialYearStartMonth,
        LocalDate currentFinancialYearStart,
        LocalDate goLiveDate,
        boolean takeOnDone,
        List<BankOpening> bankAccounts
) {
    public record BankOpening(UUID id, String name, BigDecimal openingBalance, LocalDate openingBalanceDate,
                              boolean locked, String lockedReason) {}
}

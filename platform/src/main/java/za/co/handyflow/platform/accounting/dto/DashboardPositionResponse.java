package za.co.handyflow.platform.accounting.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Headline figures from the ledger as at a date. {@code vatPayable} is negative when SARS owes the business. */
public record DashboardPositionResponse(
        LocalDate asAt,
        LocalDate yearStart,
        BigDecimal netProfitYearToDate,
        BigDecimal receivable,
        BigDecimal vatPayable,
        BigDecimal bankTotal,
        List<BankBalance> banks,
        long draftJournals,
        long openPostingProblems
) {
    public record BankBalance(UUID bankAccountId, String name, BigDecimal ledgerBalance) {}
}

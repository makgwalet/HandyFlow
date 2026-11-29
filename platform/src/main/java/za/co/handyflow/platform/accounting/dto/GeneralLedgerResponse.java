package za.co.handyflow.platform.accounting.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** One account's postings between two dates with the running balance (debit minus credit). */
public record GeneralLedgerResponse(
        String accountCode,
        String accountName,
        String accountType,
        boolean active,
        LocalDate from,
        LocalDate to,
        BigDecimal broughtForward,
        List<Line> lines,
        BigDecimal totalDebit,
        BigDecimal totalCredit,
        BigDecimal closing
) {
    public record Line(UUID journalEntryId, String entryNumber, LocalDate entryDate, String description,
                       String lineDescription, BigDecimal debit, BigDecimal credit, BigDecimal balance) {}
}

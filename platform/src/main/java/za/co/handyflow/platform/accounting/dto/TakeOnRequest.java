package za.co.handyflow.platform.accounting.dto;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Opening balances as at the go-live date: one line per account, a debit or a credit, adding up to nothing. */
public record TakeOnRequest(
        @NotNull LocalDate goLiveDate,
        List<Line> lines
) {
    public record Line(UUID accountId, BigDecimal debitAmount, BigDecimal creditAmount) {}
}

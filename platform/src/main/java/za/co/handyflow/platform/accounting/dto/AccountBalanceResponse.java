package za.co.handyflow.platform.accounting.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** One account with what is on it as at a date. {@code balance} is debit minus credit plus the opening balance; switched-off accounts are included. */
public record AccountBalanceResponse(
        UUID id,
        String accountCode,
        String accountName,
        String accountType,
        String accountSubtype,
        boolean isSystem,
        boolean active,
        BigDecimal openingBalance,
        BigDecimal debit,
        BigDecimal credit,
        BigDecimal balance,
        String description
) {}

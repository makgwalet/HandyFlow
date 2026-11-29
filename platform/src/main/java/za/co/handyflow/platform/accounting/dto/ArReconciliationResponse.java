package za.co.handyflow.platform.accounting.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Accounts Receivable in the ledger against the open invoices. {@code difference} is ledger minus invoices. */
public record ArReconciliationResponse(
        LocalDate asAt,
        BigDecimal ledgerBalance,
        BigDecimal invoiceBalance,
        BigDecimal difference,
        boolean matches,
        List<String> hints,
        long openPostingProblems,
        long draftJournals
) {}

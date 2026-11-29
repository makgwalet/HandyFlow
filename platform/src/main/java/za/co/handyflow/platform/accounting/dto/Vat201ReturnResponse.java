package za.co.handyflow.platform.accounting.dto;

import za.co.handyflow.platform.accounting.domain.rules.Vat201Rules;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A VAT period's VAT201 return: the totals from the ledger, what the preparer entered, every box, and what stands in the
 * way of attaching or closing it. {@code problems} stop the return being attached; {@code closeProblems} stop the period
 * being closed (they include the problems, and add the things only a close cares about).
 */
public record Vat201ReturnResponse(
        UUID periodId,
        LocalDate periodStart,
        LocalDate periodEnd,
        String status,
        BigDecimal ratePercent,
        BigDecimal ledgerOutputVat,
        BigDecimal ledgerInputVat,
        Vat201Rules.Entries entries,
        Vat201Rules.Boxes boxes,
        List<String> problems,
        List<String> warnings,
        List<String> closeProblems,
        Instant attachedAt,
        Instant closedAt
) {}

package za.co.handyflow.platform.bookingagency.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What one client owes on a given day, oldest first, with the total in each age bucket (CURRENT, D1_30, D31_60, D61_90, D90_PLUS). */
public record ClientStatementResponse(
        UUID clientId, String clientName, LocalDate asOf, List<Line> lines, Map<String, BigDecimal> buckets, BigDecimal totalOutstanding
) {
    public record Line(UUID invoiceId, String invoiceNumber, LocalDate invoiceDate, LocalDate dueDate,
                       BigDecimal total, BigDecimal amountPaid, BigDecimal balance, long daysOverdue, String bucket) {}
}

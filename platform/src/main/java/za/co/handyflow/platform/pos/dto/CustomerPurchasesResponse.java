package za.co.handyflow.platform.pos.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A linked customer's POS history (phase 3, C2). Totals cover everything, not just the page. Voided sales are left out.
 * {@code kind} is SALE or REFUND; {@code items} is a short "A, B +2 more" summary of the lines.
 */
public record CustomerPurchasesResponse(
        UUID customerId, long salesCount, BigDecimal salesTotal, long refundsCount, BigDecimal refundsTotal,
        BigDecimal netTotal, Instant lastPurchaseAt,
        List<Row> rows, long totalRows, int page, int size) {

    public record Row(UUID id, String transactionNumber, Instant createdAt, String kind, String status,
                      BigDecimal totalAmount, String paymentMethod, String items) {}
}

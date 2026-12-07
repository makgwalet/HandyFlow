package za.co.handyflow.platform.fuel.dto;

import java.math.BigDecimal;

/** Totals worked out by the server over every record, so a list that shows only the latest page never gives a wrong total. */
public final class ListSummaryDtos {
    private ListSummaryDtos() {}

    /** One month of dispatches (South African time). Reversed dispatches are counted separately and never in the totals. */
    public record DispatchSummary(String month, long count, long reversedCount, BigDecimal litres, long uniqueRecipients) {}

    /** Receipts, optionally for one tank. Reversed receipts are counted separately and never in the totals. */
    public record ReceiptSummary(long count, long reversedCount, BigDecimal litres, BigDecimal cost) {}
}

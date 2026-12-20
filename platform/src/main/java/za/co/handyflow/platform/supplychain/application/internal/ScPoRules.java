package za.co.handyflow.platform.supplychain.application.internal;

import za.co.handyflow.platform.supplychain.domain.enums.PoStatus;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Set;

/** SC-1: what a purchase order line may hold and when an order may be cancelled. Pure. Null means fine. */
public final class ScPoRules {
    private ScPoRules() {}

    static final BigDecimal MAX_QTY = new BigDecimal("1000000");
    static final BigDecimal MAX_COST = new BigDecimal("100000000");

    /** Catches the negative and zero numbers that used to slip under approval limits and budgets. */
    public static String lineProblem(String itemName, BigDecimal qty, BigDecimal unitCost, BigDecimal vatRate) {
        if (itemName == null || itemName.trim().isEmpty()) return "Give the line a description";
        if (itemName.length() > 255) return "The description can be at most 255 characters";
        if (qty == null || qty.signum() <= 0) return "The quantity must be more than zero";
        if (qty.compareTo(MAX_QTY) > 0) return "The quantity is too large";
        if (qty.scale() > 3) return "The quantity can have at most three decimals";
        if (unitCost == null || unitCost.signum() < 0) return "The unit cost cannot be negative";
        if (unitCost.compareTo(MAX_COST) > 0) return "The unit cost is too large";
        if (unitCost.scale() > 2) return "The unit cost can have at most two decimals";
        if (vatRate != null && (vatRate.signum() < 0 || vatRate.compareTo(new BigDecimal("100")) > 0)) return "The VAT rate must be between 0 and 100";
        return null;
    }

    /**
     * What an amount in the document's currency is worth in rand, the currency approval limits are set in (B5: a USD 9,000 order was
     * checked as R 9,000). Rand, no currency, or no usable rate leaves the amount as it is.
     */
    public static BigDecimal inRand(BigDecimal amount, String currency, BigDecimal exchangeRate) {
        if (amount == null) return null;
        if (currency == null || currency.isBlank() || "ZAR".equalsIgnoreCase(currency.trim())) return amount;
        if (exchangeRate == null || exchangeRate.signum() <= 0) return amount;
        return amount.multiply(exchangeRate).setScale(2, java.math.RoundingMode.HALF_UP);
    }

    private static final Set<PoStatus> CANCELLABLE = EnumSet.of(PoStatus.DRAFT, PoStatus.PENDING_APPROVAL, PoStatus.APPROVED,
            PoStatus.SENT, PoStatus.ACKNOWLEDGED);

    /** Why an order cannot be cancelled, or null. Goods already received or an invoice already logged must be dealt with first. */
    public static String cancelProblem(PoStatus status, BigDecimal totalReceived, long liveInvoices, String reason) {
        if (reason == null || reason.trim().length() < 3) return "Give a reason for cancelling, at least 3 characters";
        if (reason.trim().length() > 300) return "The reason can be at most 300 characters";
        if (status == PoStatus.CANCELLED) return "This order is already cancelled";
        if (status == null || !CANCELLABLE.contains(status)) {
            return "An order that is " + (status == null ? "unknown" : status.name().toLowerCase().replace('_', ' ')) + " cannot be cancelled";
        }
        if (totalReceived != null && totalReceived.signum() > 0) return "Goods have been received on this order. Reverse the receipts first, or ask for the order to be closed short";
        if (liveInvoices > 0) return "A supplier invoice is logged against this order. Cancel the invoice first";
        return null;
    }

    /** Why an order cannot be closed short, or null. Only a part-received order can; it must really have something received. */
    public static String closeShortProblem(PoStatus status, BigDecimal totalReceived, String reason) {
        if (reason == null || reason.trim().length() < 3) return "Give a reason for closing the order short, at least 3 characters";
        if (reason.trim().length() > 300) return "The reason can be at most 300 characters";
        if (status != PoStatus.PARTIALLY_RECEIVED) return "Only a part-received order can be closed short";
        if (totalReceived == null || totalReceived.signum() <= 0) return "Nothing has been received on this order. Cancel it instead";
        return null;
    }
}

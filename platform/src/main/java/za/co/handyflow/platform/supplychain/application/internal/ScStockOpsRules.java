package za.co.handyflow.platform.supplychain.application.internal;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;

/** SC-6: when stock may be moved between locations or adjusted by hand. Pure. Null means fine. */
public final class ScStockOpsRules {
    private ScStockOpsRules() {}

    public static final BigDecimal MAX_QTY = new BigDecimal("1000000");
    public static final Set<String> ADJUSTMENT_KINDS = Set.of("UP", "DOWN", "WASTE");

    private static String qtyProblem(BigDecimal qty) {
        if (qty == null || qty.signum() <= 0) return "The quantity must be more than zero";
        if (qty.compareTo(MAX_QTY) > 0) return "The quantity is too large";
        if (qty.scale() > 3) return "The quantity can have at most three decimals";
        return null;
    }

    private static String reasonProblem(String reason) {
        if (reason == null || reason.trim().length() < 3) return "Give a reason, at least 3 characters";
        if (reason.trim().length() > 300) return "The reason can be at most 300 characters";
        return null;
    }

    /** From and to must differ, and the sending location must hold enough (stock never goes negative here). */
    public static String transferProblem(UUID from, UUID to, BigDecimal qty, BigDecimal onHandAtFrom, BigDecimal reservedAtFrom, String reason) {
        if (from == null || to == null) return "Choose where the stock is coming from and going to";
        if (from.equals(to)) return "The stock is already at that location";
        String q = qtyProblem(qty);
        if (q != null) return q;
        String r = reasonProblem(reason);
        if (r != null) return r;
        BigDecimal free = (onHandAtFrom == null ? BigDecimal.ZERO : onHandAtFrom).subtract(reservedAtFrom == null ? BigDecimal.ZERO : reservedAtFrom);
        if (qty.compareTo(free) > 0) return "Only " + free.stripTrailingZeros().toPlainString() + " is available to move from that location";
        return null;
    }

    /** UP adds, DOWN and WASTE take away (never below zero). A reason is always required. */
    public static String adjustmentProblem(String kind, BigDecimal qty, BigDecimal onHand, String reason) {
        if (kind == null || !ADJUSTMENT_KINDS.contains(kind)) return "Choose whether the stock goes up, down or is written off";
        String q = qtyProblem(qty);
        if (q != null) return q;
        String r = reasonProblem(reason);
        if (r != null) return r;
        if (!"UP".equals(kind) && qty.compareTo(onHand == null ? BigDecimal.ZERO : onHand) > 0)
            return "Only " + (onHand == null ? "0" : onHand.stripTrailingZeros().toPlainString()) + " is on hand";
        return null;
    }

    /** The movement type written to the stock ledger. */
    public static String movementType(String kind) {
        return switch (kind) { case "UP" -> "ADJUSTMENT_UP"; case "WASTE" -> "WASTE"; default -> "ADJUSTMENT_DOWN"; };
    }

    /** The signed change to quantity on hand. */
    public static BigDecimal signed(String kind, BigDecimal qty) { return "UP".equals(kind) ? qty : qty.negate(); }
}

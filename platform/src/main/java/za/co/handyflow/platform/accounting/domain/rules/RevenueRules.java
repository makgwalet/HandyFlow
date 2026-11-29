package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Which income account an invoice's revenue is posted to (audit section 2: "invoice revenue always goes to 4000"). Goods
 * go to Sales - Products (4010), services, labour and subscriptions to Sales - Services (4020), rentals to Hire Income
 * (4030); a typed-in line, a package or anything else stays on Revenue (4000). The split is used only when it adds up to
 * the invoice's subtotal to the cent, so the journal always balances; otherwise everything goes to 4000 as before. Pure.
 */
public final class RevenueRules {

    public static final String DEFAULT_CODE = "4000";

    private RevenueRules() {}

    /** One invoice line's revenue (VAT-exclusive) and the kind of catalogue item it came from (null when typed in). */
    public record Line(String itemType, BigDecimal amount) {}

    /** The income account code for a kind of catalogue item. */
    public static String accountCode(String itemType) {
        if (itemType == null) return DEFAULT_CODE;
        return switch (itemType.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "PRODUCT", "CONSUMABLE" -> "4010";
            case "SERVICE", "LABOUR", "SUBSCRIPTION" -> "4020";
            case "RENTAL" -> "4030";
            default -> DEFAULT_CODE;
        };
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /**
     * The invoice's revenue by account code, in code order. Empty when the lines cannot be trusted to explain the subtotal:
     * no lines, a negative line, or lines that do not add up to {@code subtotal} to the cent. Zero lines (notes) are skipped.
     */
    public static Map<String, BigDecimal> split(BigDecimal subtotal, List<Line> lines) {
        if (lines == null || lines.isEmpty() || subtotal == null) return Map.of();
        Map<String, BigDecimal> byCode = new TreeMap<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (Line l : lines) {
            BigDecimal amount = nz(l.amount());
            if (amount.signum() < 0) return Map.of();
            if (amount.signum() == 0) continue;
            sum = sum.add(amount);
            byCode.merge(accountCode(l.itemType()), amount, BigDecimal::add);
        }
        if (byCode.isEmpty() || sum.compareTo(subtotal) != 0) return Map.of();
        return byCode;
    }

    /**
     * Shares {@code amount} out in the same proportions as {@code basis}, in whole cents that add up to exactly {@code amount}
     * (the leftover cents go to the largest remainders, ties to the lower code). Used for a credit note, which reverses the
     * accounts its invoice was posted to. Empty when there is nothing to share out or no basis.
     */
    public static Map<String, BigDecimal> apportion(BigDecimal amount, Map<String, BigDecimal> basis) {
        if (amount == null || amount.signum() <= 0 || basis == null || basis.isEmpty()) return Map.of();
        BigDecimal total = basis.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (total.signum() <= 0) return Map.of();
        BigDecimal cents = amount.movePointRight(2).setScale(0, RoundingMode.HALF_UP);
        Map<String, BigDecimal> floor = new LinkedHashMap<>();
        Map<String, BigDecimal> remainder = new LinkedHashMap<>();
        BigDecimal given = BigDecimal.ZERO;
        for (var e : new TreeMap<>(basis).entrySet()) {
            BigDecimal exact = cents.multiply(e.getValue()).divide(total, 10, RoundingMode.HALF_UP);
            BigDecimal whole = exact.setScale(0, RoundingMode.FLOOR);
            floor.put(e.getKey(), whole);
            remainder.put(e.getKey(), exact.subtract(whole));
            given = given.add(whole);
        }
        int left = cents.subtract(given).intValueExact();
        List<String> order = new ArrayList<>(remainder.keySet());
        order.sort(Comparator.<String, BigDecimal>comparing(remainder::get).reversed().thenComparing(Comparator.naturalOrder()));
        for (int i = 0; i < left; i++) floor.merge(order.get(i % order.size()), BigDecimal.ONE, BigDecimal::add);
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        floor.forEach((k, v) -> { if (v.signum() > 0) out.put(k, v.movePointLeft(2)); });
        return out;
    }
}

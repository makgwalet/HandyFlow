package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Small pure rules for a customer's purchase history, kept apart from the database. */
final class PosCustomerHistoryRules {
    private PosCustomerHistoryRules() {}

    static final int DEFAULT_SIZE = 20;
    static final int MAX_SIZE = 50;

    static int size(Integer asked) { return asked == null || asked < 1 ? DEFAULT_SIZE : Math.min(asked, MAX_SIZE); }
    static int page(Integer asked) { return asked == null || asked < 0 ? 0 : asked; }

    static BigDecimal net(BigDecimal sales, BigDecimal refunds) {
        return nz(sales).subtract(nz(refunds)).setScale(2, RoundingMode.HALF_UP);
    }

    /** "A, B, C" for up to three names, then "+N more". Blank names are skipped; repeated names count once. */
    static String itemSummary(List<String> names) {
        List<String> distinct = (names == null ? List.<String>of() : names).stream()
                .filter(n -> n != null && !n.isBlank()).map(String::trim).distinct().toList();
        if (distinct.isEmpty()) return "";
        String head = String.join(", ", distinct.subList(0, Math.min(3, distinct.size())));
        return distinct.size() > 3 ? head + " +" + (distinct.size() - 3) + " more" : head;
    }

    static String kind(java.util.UUID originalTransactionId) { return originalTransactionId == null ? "SALE" : "REFUND"; }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}

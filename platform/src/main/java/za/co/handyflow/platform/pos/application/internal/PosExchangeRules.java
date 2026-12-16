package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.pos.dto.SplitPaymentLine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Phase 2D exchange rules, kept apart from the database so they can be checked on their own.
 *
 * The returned items are settled as STORE_CREDIT (not cash) and the same amount is taken on the new sale as a VOUCHER leg
 * (also not cash), so the drawer only ever moves by the difference the customer actually pays.
 */
final class PosExchangeRules {
    private PosExchangeRules() {}

    enum Kind { EVEN, CUSTOMER_PAYS, NEW_IS_LOWER }

    record Settlement(Kind kind, BigDecimal difference) {}

    static final Set<String> DIFFERENCE_METHODS = Set.of("CASH", "CARD", "EFT");

    static BigDecimal cents(BigDecimal v) { return v == null ? BigDecimal.ZERO.setScale(2) : v.setScale(2, RoundingMode.HALF_UP); }

    static Settlement settle(BigDecimal returned, BigDecimal newTotal) {
        int c = cents(newTotal).compareTo(cents(returned));
        if (c == 0) return new Settlement(Kind.EVEN, cents(BigDecimal.ZERO));
        if (c > 0)  return new Settlement(Kind.CUSTOMER_PAYS, cents(newTotal).subtract(cents(returned)));
        return new Settlement(Kind.NEW_IS_LOWER, cents(returned).subtract(cents(newTotal)));
    }

    /** What is wrong with the way the customer pays the difference, or null when it is fine. */
    static String differenceMethodProblem(Settlement s, String method) {
        if (s.kind() == Kind.CUSTOMER_PAYS) {
            if (method == null || !DIFFERENCE_METHODS.contains(method)) {
                return "The new items cost R" + s.difference() + " more. Choose how the customer pays the difference: CASH, CARD or EFT.";
            }
        } else if (s.kind() == Kind.EVEN && method != null) {
            return "The exchange is even, so nothing is paid. Leave the payment method empty.";
        }
        return null;
    }

    static String lowerProblem(Settlement s) {
        return s.kind() != Kind.NEW_IS_LOWER ? null
                : "The new items cost R" + s.difference() + " less than the returned items. Refunding the difference inside an exchange is not built yet: "
                  + "refund the items on their own, then ring up the new sale.";
    }

    /** The split the new sale is paid with: the returned amount as a voucher leg, then the difference by the chosen method. */
    static List<SplitPaymentLine> saleLegs(BigDecimal returned, Settlement s, String method, BigDecimal tendered, String ref) {
        List<SplitPaymentLine> legs = new ArrayList<>();
        legs.add(new SplitPaymentLine("VOUCHER", cents(returned), null, null));
        if (s.kind() == Kind.CUSTOMER_PAYS) {
            legs.add(new SplitPaymentLine(method, s.difference(), "CASH".equals(method) ? tendered : null,
                    "CASH".equals(method) ? null : ref));
        }
        return legs;
    }
}

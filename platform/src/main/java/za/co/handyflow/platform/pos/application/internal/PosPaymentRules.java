package za.co.handyflow.platform.pos.application.internal;

import za.co.handyflow.platform.pos.dto.SplitPaymentLine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Payment-record rules in one place with no database or framework (design: POS_PAYMENTS_DESIGN.md, section 5).
 * They never refuse a sale that was accepted before; the sale's own checks stay where they are. These only shape
 * the rows and answer questions about them.
 */
final class PosPaymentRules {

    private PosPaymentRules() {}

    /** One tender of a sale. {@code tendered} is set for cash only. */
    record Leg(String method, BigDecimal amount, BigDecimal tendered, String ref) {}

    static BigDecimal cents(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * The tenders of a sale. A SPLIT sale has one leg per split line; any other method has one leg for the whole total.
     * A cash leg with no tendered amount is taken as exactly paid; a non-cash leg never has a tendered amount.
     */
    static List<Leg> legs(String paymentMethod, BigDecimal total, BigDecimal tendered, String paymentRef,
                          List<SplitPaymentLine> split) {
        List<Leg> out = new ArrayList<>();
        if ("SPLIT".equals(paymentMethod) && split != null && !split.isEmpty()) {
            for (SplitPaymentLine l : split) {
                out.add(leg(l.paymentMethod(), l.amount(), l.amountTendered(), l.paymentRef()));
            }
        } else {
            out.add(leg(paymentMethod == null ? "CASH" : paymentMethod, total, tendered, paymentRef));
        }
        return out;
    }

    private static Leg leg(String method, BigDecimal amount, BigDecimal tendered, String ref) {
        BigDecimal amt = cents(amount);
        BigDecimal tend = "CASH".equals(method) ? (tendered == null ? amt : cents(tendered)) : null;
        String r = ref == null || ref.isBlank() ? null : ref.trim();
        return new Leg(method, amt, tend, r);
    }

    /** True when the legs add up to the total, compared in cents. */
    static boolean legsMatchTotal(List<Leg> legs, BigDecimal total) {
        BigDecimal sum = legs.stream().map(Leg::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return cents(sum).compareTo(cents(total)) == 0;
    }

    /** Change handed back on a cash leg; zero for any other leg or when tendered is short. */
    static BigDecimal change(Leg leg) {
        if (leg.tendered() == null) return BigDecimal.ZERO;
        BigDecimal c = leg.tendered().subtract(leg.amount());
        return c.signum() > 0 ? c : BigDecimal.ZERO;
    }

    /** Most that can still be paid back against one payment. Never negative. */
    static BigDecimal refundable(BigDecimal paymentAmount, BigDecimal alreadyRefunded) {
        BigDecimal left = cents(paymentAmount).subtract(cents(alreadyRefunded));
        return left.signum() > 0 ? left : BigDecimal.ZERO.setScale(2);
    }

    /** A refund goes back by the method it came in by, unless a manager chooses another. */
    static boolean refundMethodAllowed(String originalMethod, String requestedMethod, boolean manager) {
        return requestedMethod == null || requestedMethod.equals(originalMethod) || manager;
    }

    private static final java.util.Set<String> METHODS = java.util.Set.of("CASH", "CARD", "EFT", "ACCOUNT", "VOUCHER");

    static boolean isRecordableMethod(String method) { return method != null && METHODS.contains(method); }

    /** A leg that can be stored: a known method and an amount above zero. Anything else is left out, never refused. */
    static boolean recordable(Leg leg) {
        return isRecordableMethod(leg.method()) && leg.amount().signum() > 0;
    }

    /** References are stored up to 100 characters. */
    static String storedRef(String ref) {
        return ref == null ? null : (ref.length() > 100 ? ref.substring(0, 100) : ref);
    }

    /** An original payment of a sale and how much of it can still be paid back. */
    record Original(java.util.UUID id, String method, BigDecimal remaining) {}

    /** One refund row: the original payment it offsets (null when there is none) and the amount. */
    record Alloc(java.util.UUID originalId, String method, BigDecimal amount) {}

    /**
     * Spreads a refund over the original payments made by the same method, in order, never beyond what is left of each.
     * A null method means "however each was paid" (a split sale refunded without choosing). Whatever is left over (no original,
     * or paid by another method) becomes one row with no original payment, which has no method when none was chosen.
     */
    static List<Alloc> allocateRefund(List<Original> originals, String method, BigDecimal amount) {
        List<Alloc> out = new ArrayList<>();
        BigDecimal left = cents(amount);
        if (left.signum() <= 0) return out;
        for (Original o : originals) {
            if (left.signum() <= 0) break;
            if (method != null && !o.method().equals(method)) continue;
            BigDecimal take = left.min(cents(o.remaining()));
            if (take.signum() <= 0) continue;
            out.add(new Alloc(o.id(), o.method(), take));
            left = left.subtract(take);
        }
        if (left.signum() > 0) out.add(new Alloc(null, method, left));
        return out;
    }

    /** Whether a typed card or EFT reference should be flagged (not refused) because it was used before. */
    static boolean looksLikeReuse(String ref, boolean seenBefore) {
        return ref != null && !ref.isBlank() && seenBefore;
    }
}

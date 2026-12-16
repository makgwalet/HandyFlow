package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.util.Locale;

/** Phase 2B: what a cash drop, paid-out or paid-in must look like. Pure. No limits are invented here. */
final class PosCashMovementRules {

    static final int MAX_REASON = 200;

    private PosCashMovementRules() {}

    enum Type {
        DROP(-1), PAID_OUT(-1), PAID_IN(1);
        final int sign;
        Type(int sign) { this.sign = sign; }

        static Type parse(String s) {
            if (s == null || s.isBlank()) throw new IllegalArgumentException("Say what kind of cash movement this is: DROP, PAID_OUT or PAID_IN");
            try { return valueOf(s.trim().toUpperCase(Locale.ROOT)); }
            catch (IllegalArgumentException e) { throw new IllegalArgumentException("The kind must be DROP, PAID_OUT or PAID_IN"); }
        }
    }

    /** The reason as it will be kept (trimmed, empty becomes null). Throws when one is needed and missing, or it is too long. */
    static String checkedReason(Type type, String reason) {
        String r = reason == null ? null : reason.trim();
        if (r != null && r.isEmpty()) r = null;
        if (type == Type.PAID_OUT && r == null) throw new IllegalArgumentException("Say what the money was paid out for");
        if (r != null && r.length() > MAX_REASON) throw new IllegalArgumentException("The reason must be " + MAX_REASON + " characters or fewer");
        return r;
    }

    static BigDecimal checkedAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("The amount must be more than zero");
        if (amount.scale() > 2 && amount.stripTrailingZeros().scale() > 2) throw new IllegalArgumentException("The amount can have at most two decimals");
        return amount.setScale(2, java.math.RoundingMode.UNNECESSARY);
    }

    /** What the movement does to expected cash: negative for cash out, positive for cash in. */
    static BigDecimal signed(Type type, BigDecimal amount) {
        return type.sign < 0 ? amount.negate() : amount;
    }

    /** Cash cannot leave a drawer that does not hold it: refuses when the drawer would end up below zero. */
    static boolean drawerWouldGoNegative(BigDecimal openingFloat, BigDecimal expectedAfter) {
        BigDecimal open = openingFloat == null ? BigDecimal.ZERO : openingFloat;
        BigDecimal exp = expectedAfter == null ? BigDecimal.ZERO : expectedAfter;
        return open.add(exp).signum() < 0;
    }
}

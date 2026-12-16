package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;

/**
 * Pure session-journal rules (no Spring, no database), POS audit F-06.
 * Cost of sales and inventory are not posted here: they depend on who owns stock (decision OD-01).
 */
final class PosLedgerRules {

    private PosLedgerRules() {}

    /**
     * What to post: the amounts are always positive; {@code reversed} says the direction is the opposite of a sale
     * (debit revenue and VAT, credit the clearing account).
     */
    record Plan(boolean reversed, BigDecimal total, BigDecimal revenue, BigDecimal vat) {}

    /**
     * @param total        sales for the session, net of refunds when {@code allowReversal}
     * @param vat          VAT inside that total
     * @param allowReversal old rule (false): nothing is posted unless the total is above zero.
     *                      New rule (true): a negative total is posted the other way round.
     * @return null when there is nothing to post
     */
    static Plan plan(BigDecimal total, BigDecimal vat, boolean allowReversal) {
        if (total == null || total.signum() == 0) return null;
        if (total.signum() < 0 && !allowReversal) return null;
        boolean reversed = total.signum() < 0;
        BigDecimal t = total.abs();
        BigDecimal v = (vat == null ? BigDecimal.ZERO : vat).abs();
        if (v.compareTo(t) > 0) v = t;       // VAT can never exceed the total
        return new Plan(reversed, t, t.subtract(v), v);
    }
}

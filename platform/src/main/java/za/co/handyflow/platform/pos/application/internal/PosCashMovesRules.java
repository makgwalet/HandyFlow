package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;

/** POS-6: the journal for a shift's paid-outs (an expense) and cash drops (cash moved to a safe or bank account). Pure. */
final class PosCashMovesRules {
    private PosCashMovesRules() {}

    /** Amounts are positive; a type with no account code is left out (0). */
    record Plan(BigDecimal paidOut, BigDecimal drop, BigDecimal total) {}

    /** @return null when there is nothing to post */
    static Plan plan(BigDecimal paidOut, BigDecimal drop, boolean paidOutCoded, boolean dropCoded) {
        BigDecimal p = paidOutCoded && paidOut != null && paidOut.signum() > 0 ? paidOut : BigDecimal.ZERO;
        BigDecimal d = dropCoded && drop != null && drop.signum() > 0 ? drop : BigDecimal.ZERO;
        BigDecimal t = p.add(d);
        return t.signum() == 0 ? null : new Plan(p, d, t);
    }

    /** A code is letters, digits and . _ - only, at most 20; blank means "not set". Returns null when fine, else what is wrong. */
    static String codeProblem(String code) {
        if (code == null || code.isBlank()) return null;
        String c = code.trim();
        if (c.length() > 20) return "An account code can be at most 20 characters";
        if (!c.matches("[A-Za-z0-9._-]+")) return "An account code can only use letters, digits, dot, dash and underscore";
        return null;
    }
}

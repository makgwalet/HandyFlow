package za.co.handyflow.platform.pos.application.internal;

/**
 * L1: who may be enrolled in the loyalty programme (decision OD-11, Q18). Pure. A customer is enrolled only with a recorded consent in CRM that covers
 * loyalty; the programme must be on; a blocked customer cannot be enrolled. Nothing here decides what points are worth or how they are earned (L2).
 */
final class PosLoyaltyRules {

    private PosLoyaltyRules() {}

    /** The purpose a CRM consent must list for enrolment. */
    static final String CONSENT_PURPOSE = "LOYALTY";
    static final String ACTIVE = "ACTIVE", WITHDRAWN = "WITHDRAWN";

    static final String NEEDS_CONSENT = "This customer has not agreed to the loyalty programme. Record their consent in CRM first (purpose LOYALTY).";

    /** Null when the customer may be enrolled. */
    static String enrolProblem(boolean enabled, boolean customerFound, boolean blocked, boolean hasConsent) {
        if (!enabled) return "The loyalty programme is not turned on for this business";
        if (!customerFound) return "That customer was not found";
        if (blocked) return "A blocked customer cannot be enrolled";
        if (!hasConsent) return NEEDS_CONSENT;
        return null;
    }

    /** Null when a member may be withdrawn. A reason is needed, and one already withdrawn is left alone. */
    static String withdrawProblem(String status, String reason) {
        if (WITHDRAWN.equals(status)) return "This member has already withdrawn";
        if (reason == null || reason.isBlank()) return "Say why the member is being withdrawn";
        return null;
    }

    /** Null when the loyalty settings may be saved. Nothing to validate beyond the switch yet. */
    static String settingsProblem(Boolean enabled) { return enabled == null ? "Say whether the programme is on" : null; }

    // ── Earning (L2) ──────────────────────────────────────────────────────────

    static final String EARN = "EARN";

    /**
     * Whole points earned on {@code spend} at {@code rate} points per rand, rounded DOWN (a part-point is never given). No rate, or a spend of nothing
     * or less, earns nothing. A point has no cash value here (Q17); this only counts points.
     */
    static long points(java.math.BigDecimal spend, java.math.BigDecimal rate) {
        if (spend == null || rate == null || spend.signum() <= 0 || rate.signum() <= 0) return 0;
        return spend.multiply(rate).setScale(0, java.math.RoundingMode.DOWN).longValueExact();
    }

    /** The key that makes a sale earn once. */
    static String earnKey(java.util.UUID saleId) { return EARN + ":" + saleId; }

    /**
     * Null when this sale may earn points; otherwise the plain reason it does not (kept for the person who asks why). Order matters: the programme being
     * off or having no rate is said before anything about the customer.
     */
    static String earnSkip(boolean enabled, java.math.BigDecimal rate, boolean isSale, boolean completed, boolean hasCustomer, boolean memberActive, boolean consentLive) {
        if (!enabled) return "The loyalty programme is not turned on";
        if (rate == null || rate.signum() <= 0) return "No earn rate has been set";
        if (!isSale) return "Only a sale earns points, not a refund";
        if (!completed) return "The sale is not completed";
        if (!hasCustomer) return "The sale has no customer";
        if (!memberActive) return "The customer is not an active loyalty member";
        if (!consentLive) return "The customer's loyalty consent is no longer on record";
        return null;
    }

    /** Null when the earn rate may be saved. A rate is optional (none means no earning), but if given it must be between 0 and 1000 points per rand. */
    static String earnRateProblem(java.math.BigDecimal rate) {
        if (rate == null) return null;
        if (rate.signum() <= 0) return "The earn rate must be more than zero, or left empty for no earning";
        if (rate.compareTo(java.math.BigDecimal.valueOf(1000)) > 0) return "The earn rate cannot be more than 1000 points per rand";
        return null;
    }

    // ── Reversal on refund or void (L4) ───────────────────────────────────────

    static final String REVERSE = "REVERSE";

    /** What to take back: {@code points} now, and any {@code shortfall} the member's balance could not cover. */
    record Reversal(long points, long shortfall) {}

    /** The key that makes one refund reverse once. */
    static String reverseRefundKey(java.util.UUID refundId) { return REVERSE + ":" + refundId; }
    /** The key that makes one void reverse once. */
    static String reverseVoidKey(java.util.UUID saleId) { return REVERSE + ":VOID:" + saleId; }

    /**
     * How many points to take back so the member keeps points only for what they still keep. Points follow the money: the share of the sale refunded so far,
     * rounded DOWN, except that a sale refunded in full (or voided) gives back every point it earned. Never more than what is still unreversed, and never
     * more than the member's balance (the balance cannot go below zero; any gap is reported as the shortfall, not hidden).
     */
    static Reversal reversal(long earned, long alreadyReversed, java.math.BigDecimal saleTotal, java.math.BigDecimal refundedSoFar, long balance) {
        long remaining = Math.max(0, earned - alreadyReversed);
        if (earned <= 0 || remaining == 0 || saleTotal == null || refundedSoFar == null || refundedSoFar.signum() <= 0) return new Reversal(0, 0);
        long target = saleTotal.signum() <= 0 || refundedSoFar.compareTo(saleTotal) >= 0
                ? earned
                : java.math.BigDecimal.valueOf(earned).multiply(refundedSoFar).divide(saleTotal, 0, java.math.RoundingMode.DOWN).longValueExact();
        long want = Math.min(Math.max(0, target - alreadyReversed), remaining);
        long give = Math.min(want, Math.max(0, balance));
        return new Reversal(give, want - give);
    }

    // ── Report (L6) ───────────────────────────────────────────────────────────

    static final int REPORT_DEFAULT_DAYS = 30, REPORT_MAX_DAYS = 366;

    /** The number of days a report looks back: 30 when not given, otherwise 1 to 366, anything else refused. Null when fine. */
    static String reportDaysProblem(Integer days) {
        if (days == null) return null;
        if (days < 1 || days > REPORT_MAX_DAYS) return "Days must be between 1 and " + REPORT_MAX_DAYS;
        return null;
    }

    static int reportDays(Integer days) { return days == null ? REPORT_DEFAULT_DAYS : days; }

    /**
     * Points taken back as a share of points earned, in whole percent, rounded down; null when nothing was earned. Only counts points, never money.
     */
    static Long reversedPercent(long earned, long reversed) {
        if (earned <= 0) return null;
        return Math.min(100L, Math.max(0L, reversed) * 100 / earned);
    }
}

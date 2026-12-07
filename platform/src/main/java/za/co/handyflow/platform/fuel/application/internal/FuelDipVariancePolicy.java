package za.co.handyflow.platform.fuel.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * What to do about a dip that came in below the book.
 * <ul>
 *   <li>Tolerance: a shortfall inside either limit (litres, or per cent of the book) is normal measurement error and temperature shrinkage.
 *       It is recorded but nobody is alerted. With no tolerance set, every shortfall alerts, as before.</li>
 *   <li>SMS: with no SMS limit set, every alert that passes the tolerance also goes by SMS, as before. With one set, SMS is only for a shortfall
 *       above it (above either limit that is set); a smaller one goes in-app and email only.</li>
 * </ul>
 * Every number is the company's own; none is built in.
 */
public final class FuelDipVariancePolicy {
    public enum Action { WITHIN_TOLERANCE, ALERT, ALERT_WITH_SMS }

    private FuelDipVariancePolicy() {}

    /**
     * @param shortfall litres below the book, positive (the absolute value of a negative variance)
     * @param book      the book level the dip was compared with
     */
    public static Action classify(BigDecimal shortfall, BigDecimal book,
                                  BigDecimal tolLitres, BigDecimal tolPct, BigDecimal smsLitres, BigDecimal smsPct) {
        if (shortfall == null || shortfall.signum() <= 0) return Action.WITHIN_TOLERANCE;
        boolean anyTol = tolLitres != null || tolPct != null;
        if (anyTol && (within(shortfall, book, tolLitres) || within(shortfall, book, tolPct, true))) return Action.WITHIN_TOLERANCE;
        boolean anySms = smsLitres != null || smsPct != null;
        if (!anySms) return Action.ALERT_WITH_SMS;
        boolean exceeds = (smsLitres != null && shortfall.compareTo(smsLitres) > 0) || (smsPct != null && exceedsPct(shortfall, book, smsPct));
        return exceeds ? Action.ALERT_WITH_SMS : Action.ALERT;
    }

    private static boolean within(BigDecimal shortfall, BigDecimal book, BigDecimal litres) {
        return litres != null && shortfall.compareTo(litres) <= 0;
    }

    private static boolean within(BigDecimal shortfall, BigDecimal book, BigDecimal pct, boolean isPct) {
        return pct != null && !exceedsPct(shortfall, book, pct);
    }

    /** More than pct per cent of the book. A book of zero or less has no percentage, so any shortfall exceeds it. */
    private static boolean exceedsPct(BigDecimal shortfall, BigDecimal book, BigDecimal pct) {
        if (book == null || book.signum() <= 0) return true;
        BigDecimal allowed = book.multiply(pct).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
        return shortfall.compareTo(allowed) > 0;
    }
}

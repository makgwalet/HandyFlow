package za.co.handyflow.platform.compliancetender.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The 80/20 and 90/10 preference point systems used to score South African public tenders (PPPFA and its 2022 Regulations). Pure arithmetic, no state.
 * <p>
 * Checked on 2 December 2026 against the Preferential Procurement Regulations, 2022 (National Treasury) and the 2017 Regulations they replaced.
 * The tender document always wins. What the rules say:
 * <ul>
 *   <li>80/20 applies up to and including R50 million (VAT included); 90/10 above that. The 2022 Regulations have no lower limit; the R30 000 floor was in the 2017 Regulations.</li>
 *   <li>Price points = P x (1 - (Pt - Pmin) / Pmin), where Pt is the bid price under consideration and Pmin the lowest acceptable bid; never below zero.</li>
 *   <li>The 2022 Regulations score "specific goals" set in each tender document (up to 20 points under 80/20, up to 10 under 90/10), not B-BBEE levels, so the document's own points are
 *       the ones to use and this calculator takes them directly when the caller supplies them. The level tables below are the 2017 ones, kept for tender documents that still use them
 *       as their specific goal.</li>
 *   <li>Points are rounded to two decimal places, half up.</li>
 * </ul>
 */
public final class PreferencePointRules {

    private PreferencePointRules() {}

    /** The 2017 Regulations' lower limit. Not in the 2022 Regulations; kept so the screen can say that small purchases are often bought by quotation. */
    public static final BigDecimal MIN_VALUE = new BigDecimal("30000");
    public static final BigDecimal EIGHTY_TWENTY_CEILING = new BigDecimal("50000000");
    public static final String EIGHTY_TWENTY = "80/20";
    public static final String NINETY_TEN = "90/10";

    /** 2017 Regulations, B-BBEE level 1 to 8: 20,18,14,12,8,6,4,2 points under 80/20. Level 0 means non-compliant. */
    private static final int[] TWENTY = {0, 20, 18, 14, 12, 8, 6, 4, 2};
    /** 2017 Regulations, 90/10: 10,9,6,5,4,3,2,1. This is not half of the 80/20 table (levels 3 and 4 differ). */
    private static final int[] TEN = {0, 10, 9, 6, 5, 4, 3, 2, 1};

    /** "80/20" up to R50 million, "90/10" above; null when no value is given. Values under R30 000 are scored too (see {@link #MIN_VALUE}). */
    public static String systemFor(BigDecimal estimatedValueInclVat) {
        if (estimatedValueInclVat == null || estimatedValueInclVat.signum() <= 0) return null;
        return estimatedValueInclVat.compareTo(EIGHTY_TWENTY_CEILING) <= 0 ? EIGHTY_TWENTY : NINETY_TEN;
    }

    public static int pricePointsAvailable(String system) {
        return EIGHTY_TWENTY.equals(system) ? 80 : 90;
    }

    public static int preferencePointsAvailable(String system) {
        return EIGHTY_TWENTY.equals(system) ? 20 : 10;
    }

    /** Points for a B-BBEE level from the 2017 tables; 0 for non-compliant (level 0 or anything outside 1 to 8). */
    public static BigDecimal bbbeePoints(String system, int level) {
        boolean valid = level >= 1 && level <= 8;
        return BigDecimal.valueOf(valid ? (EIGHTY_TWENTY.equals(system) ? TWENTY[level] : TEN[level]) : 0);
    }

    /** Price points for a bid of {@code price} when the lowest acceptable bid is {@code lowest}. */
    public static BigDecimal pricePoints(String system, BigDecimal price, BigDecimal lowest) {
        if (price == null || lowest == null || price.signum() <= 0 || lowest.signum() <= 0) {
            throw new IllegalArgumentException("Prices must be greater than zero.");
        }
        BigDecimal ratio = price.subtract(lowest).divide(lowest, 10, RoundingMode.HALF_UP);
        BigDecimal points = BigDecimal.valueOf(pricePointsAvailable(system)).multiply(BigDecimal.ONE.subtract(ratio));
        return points.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    /** What a bid is worth in total, before anyone else's price is known to be lower. */
    public record Score(String system, BigDecimal pricePoints, BigDecimal preferencePoints, BigDecimal total) {}

    public static Score score(String system, BigDecimal price, BigDecimal lowest, BigDecimal preferencePoints) {
        BigDecimal pref = preferencePoints == null ? BigDecimal.ZERO : preferencePoints;
        if (pref.signum() < 0 || pref.compareTo(BigDecimal.valueOf(preferencePointsAvailable(system))) > 0) {
            throw new IllegalArgumentException("Preference points must be between 0 and " + preferencePointsAvailable(system) + " under " + system + ".");
        }
        BigDecimal pp = pricePoints(system, price, lowest);
        return new Score(system, pp, pref.setScale(2, RoundingMode.HALF_UP), pp.add(pref).setScale(2, RoundingMode.HALF_UP));
    }

    /**
     * The most our price can exceed a competitor's and still win on points, given our preference points and theirs. Zero or negative means we cannot win on
     * price alone and would need the lower price. Both bids are scored against the lower price, so the answer is exact for two bidders.
     */
    public static BigDecimal highestWinningPriceRatio(String system, BigDecimal ourPref, BigDecimal theirPref) {
        // our total = P(1 - (x-1)) + ourPref ; theirs = P + theirPref (they hold the lowest price), so x - 1 = (ourPref - theirPref) / P
        BigDecimal edge = ourPref.subtract(theirPref);
        return edge.divide(BigDecimal.valueOf(pricePointsAvailable(system)), 6, RoundingMode.HALF_UP);
    }
}

package za.co.handyflow.platform.catalogue.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * An item's tax treatment as one of three classes, instead of a free VAT percentage.
 * <ul>
 *   <li>STANDARD: charged at the company's standard rate. Invoicing and quotes work out the rate on the day, so a rate change needs no item edits.</li>
 *   <li>ZERO_RATED: 0% VAT, still a VAT-registered supply.</li>
 *   <li>EXEMPT: no VAT, an exempt supply.</li>
 * </ul>
 * The stored columns are unchanged: the class is read from the rate and the exempt flag, so nothing needs migrating.
 * A company that is not VAT registered is handled when a document is made, whatever the class.
 */
public final class TaxClassRules {
    private TaxClassRules() {}

    public enum TaxClass { STANDARD, ZERO_RATED, EXEMPT }

    public record Resolved(TaxClass taxClass, BigDecimal rate, boolean exempt) {}

    /** The class a stored rate and exempt flag stand for. A non-zero rate of any size reads as standard. */
    public static TaxClass classOf(BigDecimal rate, boolean exempt) {
        if (exempt) return TaxClass.EXEMPT;
        return rate == null || rate.signum() != 0 ? TaxClass.STANDARD : TaxClass.ZERO_RATED;
    }

    /**
     * What to store for a request. No rate means the standard rate. Only the standard rate and 0% are accepted;
     * an item that already carries some other rate may keep it, so old data can still be edited.
     *
     * @param standard the standard rate in percent, or null when unknown (then any rate is accepted as before)
     * @param existingRate the rate the item has now, or null for a new item
     */
    public static Resolved resolve(BigDecimal requested, boolean exempt, BigDecimal standard, BigDecimal existingRate) {
        if (exempt) return new Resolved(TaxClass.EXEMPT, zero(), true);
        BigDecimal std = standard == null ? null : standard.setScale(2, RoundingMode.HALF_UP);
        BigDecimal rate = requested == null ? (std == null ? zero() : std) : requested.setScale(2, RoundingMode.HALF_UP);
        if (rate.signum() == 0) return new Resolved(TaxClass.ZERO_RATED, zero(), false);
        boolean fine = std == null || rate.compareTo(std) == 0
                || (existingRate != null && rate.compareTo(existingRate.setScale(2, RoundingMode.HALF_UP)) == 0);
        if (!fine) throw new IllegalArgumentException("Choose a tax class: Standard (" + std.stripTrailingZeros().toPlainString()
                + "%), Zero-rated (0%) or Exempt. Other percentages are not accepted.");
        return new Resolved(TaxClass.STANDARD, rate, false);
    }

    private static BigDecimal zero() { return new BigDecimal("0.00"); }
}

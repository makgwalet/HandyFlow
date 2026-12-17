package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;

/**
 * The VAT rate for one till line when the business follows its company VAT setting (T1). Pure.
 * Not registered: 0% on every line. Registered: exempt and zero-rated items 0%, standard items the company's rate on the day.
 * A custom item (no catalogue link) is standard until the till can choose a class (T4). Nothing here is a tax opinion.
 */
final class PosVatRules {

    enum ItemClass { STANDARD, ZERO_RATED, EXEMPT }

    private PosVatRules() {}

    /** Same reading the Catalogue uses: exempt flag first, then a zero rate is zero-rated, any other rate (or none) is standard. */
    static ItemClass classOf(BigDecimal itemRate, boolean exempt) {
        if (exempt) return ItemClass.EXEMPT;
        return itemRate != null && itemRate.signum() == 0 ? ItemClass.ZERO_RATED : ItemClass.STANDARD;
    }

    /**
     * The class a cashier chose for a custom item (one with no catalogue link). Empty means standard, as before. Anything else is
     * refused in plain words rather than guessed. Case and dashes are forgiven.
     */
    static ItemClass customClass(String chosen) {
        if (chosen == null || chosen.isBlank()) return ItemClass.STANDARD;
        String c = chosen.trim().toUpperCase().replace('-', '_').replace(' ', '_');
        return switch (c) {
            case "STANDARD" -> ItemClass.STANDARD;
            case "ZERO_RATED", "ZERO" -> ItemClass.ZERO_RATED;
            case "EXEMPT" -> ItemClass.EXEMPT;
            default -> throw new IllegalArgumentException("Choose standard, zero-rated or exempt for this item.");
        };
    }

    static BigDecimal rate(boolean registered, BigDecimal companyRatePercent, ItemClass itemClass) {
        if (!registered || itemClass != ItemClass.STANDARD) return BigDecimal.ZERO.setScale(2);
        return companyRatePercent == null ? BigDecimal.ZERO.setScale(2) : companyRatePercent;
    }
}

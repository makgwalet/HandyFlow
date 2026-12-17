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

    static BigDecimal rate(boolean registered, BigDecimal companyRatePercent, ItemClass itemClass) {
        if (!registered || itemClass != ItemClass.STANDARD) return BigDecimal.ZERO.setScale(2);
        return companyRatePercent == null ? BigDecimal.ZERO.setScale(2) : companyRatePercent;
    }
}

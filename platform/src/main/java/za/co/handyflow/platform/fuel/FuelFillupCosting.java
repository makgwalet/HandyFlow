package za.co.handyflow.platform.fuel;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * What a vehicle's fill-up from the company's own tank costs (audit E5). Own-use fuel is dispatched with no selling price, so costing it at
 * the selling price left it as "unpriced" and own-tank diesel never reached cost per km. It is costed at what it cost the company, the tank's
 * average cost when it left; the selling price is only a fallback for a tank with no cost recorded.
 */
public final class FuelFillupCosting {
    private FuelFillupCosting() {}

    /** Cost per litre to put on the fill-up, or null when neither a cost nor a price is known. */
    public static BigDecimal unitCost(BigDecimal costPerLitreAtSale, BigDecimal sellingPricePerLitre) {
        if (costPerLitreAtSale != null && costPerLitreAtSale.signum() > 0) return costPerLitreAtSale;
        if (sellingPricePerLitre != null && sellingPricePerLitre.signum() > 0) return sellingPricePerLitre;
        return null;
    }

    /** Litres x unit cost to the cent, or null when there is no unit cost. */
    public static BigDecimal totalCost(BigDecimal litres, BigDecimal unitCost) {
        if (litres == null || unitCost == null) return null;
        return litres.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
    }
}

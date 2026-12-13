package za.co.handyflow.platform.projects.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** What a change order costs us and what the client is charged for it. Pure. */
public final class ChangePriceRules {
    private ChangePriceRules() {}

    /** Cost plus the company's usual markup, to the cent. A reduction (negative cost) gets no markup: it is passed on as it is. */
    public static BigDecimal suggest(BigDecimal cost, BigDecimal markupPct) {
        BigDecimal c = cost == null ? BigDecimal.ZERO : cost;
        if (c.signum() <= 0 || markupPct == null || markupPct.signum() <= 0) return c.setScale(2, RoundingMode.HALF_UP);
        return c.multiply(BigDecimal.ONE.add(markupPct.movePointLeft(2))).setScale(2, RoundingMode.HALF_UP);
    }

    /** The price typed in, or the suggestion when none was. */
    public static BigDecimal choose(BigDecimal typed, BigDecimal cost, BigDecimal markupPct) {
        return typed != null ? typed.setScale(2, RoundingMode.HALF_UP) : suggest(cost, markupPct);
    }

    /** A change order made before prices existed has no stored price: it was always shown at cost. */
    public static BigDecimal effective(BigDecimal storedPrice, BigDecimal cost) {
        return storedPrice != null ? storedPrice : (cost == null ? BigDecimal.ZERO : cost);
    }

    /** New contract value after an approved change order; a project with no contract value stays without one. */
    public static BigDecimal newContractValue(BigDecimal contractValue, BigDecimal price) {
        return contractValue == null ? null : contractValue.add(price == null ? BigDecimal.ZERO : price);
    }
}

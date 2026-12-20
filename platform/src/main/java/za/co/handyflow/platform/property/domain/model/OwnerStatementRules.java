package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** The sums on an owner statement (PR-11). Pure. Commission is on money collected; a negative month is carried to the next one. */
public final class OwnerStatementRules {
    private OwnerStatementRules() {}

    public record Result(BigDecimal commissionExcl, BigDecimal commissionVat, BigDecimal reserve, BigDecimal payout, BigDecimal carriedForward) {}

    private static BigDecimal r2(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    /**
     * @param collected      rent and other charges received in the month (deposits are not included: they stay in trust for the tenant)
     * @param commissionPct  the agency's commission as a percent of what was collected
     * @param vatOnCommission whether VAT is added to the commission
     * @param vatPct         the VAT rate in percent
     * @param expenses       costs paid for the owner, VAT included
     * @param reservePerMonth the amount held back each month, if the owner's money allows
     * @param broughtForward a negative amount carried from an earlier month, or zero
     */
    public static Result compute(BigDecimal collected, BigDecimal commissionPct, boolean vatOnCommission, BigDecimal vatPct,
                                 BigDecimal expenses, BigDecimal reservePerMonth, BigDecimal broughtForward) {
        BigDecimal comm = r2(collected.multiply(commissionPct).divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP));
        BigDecimal vat = vatOnCommission ? r2(comm.multiply(vatPct).divide(BigDecimal.valueOf(100), 10, RoundingMode.HALF_UP)) : r2(BigDecimal.ZERO);
        BigDecimal raw = collected.subtract(comm).subtract(vat).subtract(expenses).add(broughtForward == null ? BigDecimal.ZERO : broughtForward);
        BigDecimal reserve = r2(reservePerMonth.min(raw.max(BigDecimal.ZERO)));
        BigDecimal payout = r2(raw.subtract(reserve).max(BigDecimal.ZERO));
        BigDecimal carried = r2(raw.min(BigDecimal.ZERO));
        return new Result(comm, vat, reserve, payout, carried);
    }
}

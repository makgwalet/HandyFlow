package za.co.handyflow.platform.creative.application.internal;

import za.co.handyflow.platform.creative.dto.CostingResponse;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** Money maths for a job: what it has cost, what is left of the budget, and the margin on what was quoted. Pure. All money is excluding VAT. */
public final class CreCostingRules {

    /**
     * What a person without the finance permission may see: hours, dates, people and notes. Rates, what time cost, other costs, the quote,
     * the budget and the margin are removed. Hours with no rate are still counted, because that tells them nothing about money.
     */
    public static CostingResponse withoutMoney(CostingResponse r) {
        CostingResponse.Summary s = r.summary();
        CostingResponse.Summary hidden = new CostingResponse.Summary(null, null, s.loggedHours(), s.estimatedHours(), s.unratedHours(), null, null, null,
                null, null, null, null, false, null, s.billableHours(), s.nonBillableHours());
        List<CostingResponse.TimeView> time = r.time().stream().map(t -> new CostingResponse.TimeView(t.id(), t.taskId(), t.userId(), t.workDate(), t.hours(),
                null, null, t.description(), t.createdAt(), t.billable())).toList();
        return new CostingResponse(null, r.editable(), null, hidden, time, List.of(), true);
    }


    private CreCostingRules() {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    /** One time entry as costing sees it. A null rate means no rate was known: the hours count, the cost does not. */
    public record Entry(BigDecimal hours, BigDecimal rate) {}

    /**
     * @param revenue          what the job was quoted at, excluding VAT; null when there is no quote
     * @param budget           the internal budget; null when none was set
     * @param marginPercent    margin as a percentage of revenue, one decimal; null when there is no revenue
     * @param budgetUsedPercent total cost as a percentage of the budget, one decimal; null when there is no budget
     * @param remainingBudget  budget less total cost (negative when over); null when there is no budget
     * @param unratedHours     hours logged with no rate, whose cost is therefore missing from the total
     */
    public record Summary(BigDecimal revenue, BigDecimal budget, BigDecimal loggedHours, BigDecimal estimatedHours, BigDecimal unratedHours,
                          BigDecimal timeCost, BigDecimal otherCost, BigDecimal totalCost, BigDecimal margin, BigDecimal marginPercent,
                          BigDecimal budgetUsedPercent, BigDecimal remainingBudget, boolean overBudget, BigDecimal freelancerCost) {}

    public static Summary summarise(BigDecimal revenue, BigDecimal budget, BigDecimal estimatedHours, List<Entry> entries, List<BigDecimal> otherCosts) {
        return summarise(revenue, budget, estimatedHours, entries, otherCosts, BigDecimal.ZERO);
    }

    /** {@code freelancerCost}: approved freelancer entries in rand; it adds to the total cost, so it comes off the margin and counts against the budget. */
    public static Summary summarise(BigDecimal revenue, BigDecimal budget, BigDecimal estimatedHours, List<Entry> entries, List<BigDecimal> otherCosts,
                                    BigDecimal freelancerCost) {
        BigDecimal hours = BigDecimal.ZERO, unrated = BigDecimal.ZERO, timeCost = BigDecimal.ZERO, other = BigDecimal.ZERO;
        for (Entry e : entries) {
            hours = hours.add(e.hours());
            if (e.rate() == null) unrated = unrated.add(e.hours());
            else timeCost = timeCost.add(e.hours().multiply(e.rate()));
        }
        for (BigDecimal c : otherCosts) other = other.add(c);
        timeCost = money(timeCost);
        other = money(other);
        BigDecimal freelancer = money(freelancerCost == null ? BigDecimal.ZERO : freelancerCost);
        BigDecimal total = timeCost.add(other).add(freelancer);
        BigDecimal margin = revenue == null ? null : money(revenue.subtract(total));
        BigDecimal marginPct = revenue != null && revenue.signum() > 0 ? margin.multiply(HUNDRED).divide(revenue, 1, RoundingMode.HALF_UP) : null;
        BigDecimal usedPct = budget != null && budget.signum() > 0 ? total.multiply(HUNDRED).divide(budget, 1, RoundingMode.HALF_UP) : null;
        BigDecimal remaining = budget == null ? null : money(budget.subtract(total));
        boolean over = budget != null && total.compareTo(budget) > 0;
        return new Summary(revenue, budget, hours, estimatedHours == null ? BigDecimal.ZERO : estimatedHours, unrated,
                timeCost, other, total, margin, marginPct, usedPct, remaining, over, freelancer);
    }

    private static BigDecimal money(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }

    /** Time can be logged and costs added until the job is cancelled or invoiced. */
    public static boolean costingOpen(String jobStatus) {
        return !"CANCELLED".equals(jobStatus) && !"INVOICED".equals(jobStatus);
    }
}

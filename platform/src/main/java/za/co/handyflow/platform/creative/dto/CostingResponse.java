package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A job's time, other costs and the money summary. All money excludes VAT. {@code freelancerCost} is approved freelancer entries only, and is part of {@code totalCost}. {@code moneyHidden}: the caller may not see rates, costs or margin, so those are empty. */
public record CostingResponse(
        BigDecimal defaultHourlyRate,
        boolean editable,
        BigDecimal approvedScopeAmount,
        Summary summary,
        List<TimeView> time,
        List<CostView> costs,
        boolean moneyHidden
) {
    public record Summary(BigDecimal revenue, BigDecimal budget, BigDecimal loggedHours, BigDecimal estimatedHours, BigDecimal unratedHours,
                          BigDecimal timeCost, BigDecimal otherCost, BigDecimal totalCost, BigDecimal margin, BigDecimal marginPercent,
                          BigDecimal budgetUsedPercent, BigDecimal remainingBudget, boolean overBudget,
                          BigDecimal freelancerCost, BigDecimal billableHours, BigDecimal nonBillableHours) {
        /** Without freelancer figures: no freelancer cost, and all hours counted as billable. */
        public Summary(BigDecimal revenue, BigDecimal budget, BigDecimal loggedHours, BigDecimal estimatedHours, BigDecimal unratedHours,
                       BigDecimal timeCost, BigDecimal otherCost, BigDecimal totalCost, BigDecimal margin, BigDecimal marginPercent,
                       BigDecimal budgetUsedPercent, BigDecimal remainingBudget, boolean overBudget) {
            this(revenue, budget, loggedHours, estimatedHours, unratedHours, timeCost, otherCost, totalCost, margin, marginPercent,
                    budgetUsedPercent, remainingBudget, overBudget, BigDecimal.ZERO, loggedHours, BigDecimal.ZERO);
        }
    }

    public record TimeView(UUID id, UUID taskId, UUID userId, LocalDate workDate, BigDecimal hours, BigDecimal hourlyRate, BigDecimal cost,
                           String description, Instant createdAt, boolean billable) {
        public TimeView(UUID id, UUID taskId, UUID userId, LocalDate workDate, BigDecimal hours, BigDecimal hourlyRate, BigDecimal cost,
                        String description, Instant createdAt) {
            this(id, taskId, userId, workDate, hours, hourlyRate, cost, description, createdAt, true);
        }
    }

    public record CostView(UUID id, String description, String supplier, BigDecimal amount, LocalDate costDate, Instant createdAt) {}
}

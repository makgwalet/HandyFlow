package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A job's time, other costs and the money summary. All money excludes VAT. {@code moneyHidden}: the caller may not see rates, costs or margin, so those are empty. */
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
                          BigDecimal budgetUsedPercent, BigDecimal remainingBudget, boolean overBudget) {}

    public record TimeView(UUID id, UUID taskId, UUID userId, LocalDate workDate, BigDecimal hours, BigDecimal hourlyRate, BigDecimal cost,
                           String description, Instant createdAt) {}

    public record CostView(UUID id, String description, String supplier, BigDecimal amount, LocalDate costDate, Instant createdAt) {}
}

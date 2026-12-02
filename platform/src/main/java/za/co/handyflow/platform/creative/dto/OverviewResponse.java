package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** One page for the person running the studio. Money excludes VAT. {@code last90Days} covers jobs created in the last 90 days. */
public record OverviewResponse(
        long inProgress, long awaitingApproval, long awaitingApprovalOver7Days, long overdue, long dueNext7Days, long openScopeChanges,
        long activeRetainers, BigDecimal retainerMonthlyFees, long retainerMonthsToInvoice,
        Last90Days last90Days) {

    public record Last90Days(BigDecimal revenue, BigDecimal cost, BigDecimal margin, BigDecimal marginPercent, BigDecimal unratedHours,
                             int jobsWithoutRevenue, boolean truncated, List<LossJob> lossMakingJobs) {}

    public record LossJob(UUID id, String title, BigDecimal revenue, BigDecimal cost, BigDecimal margin) {}
}

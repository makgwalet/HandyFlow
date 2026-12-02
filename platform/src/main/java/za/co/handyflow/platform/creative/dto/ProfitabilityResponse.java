package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Profitability of jobs created in a period, excluding VAT. {@code truncated} means more jobs matched than the report reads. */
public record ProfitabilityResponse(LocalDate from, LocalDate to, String groupBy, boolean truncated, Row total, List<Row> rows) {
    public record Row(String key, String label, int jobs, int jobsWithoutRevenue, BigDecimal revenue, BigDecimal cost, BigDecimal margin,
                      BigDecimal marginPercent, BigDecimal hours, BigDecimal unratedHours, boolean lossMaking, BigDecimal freelancerCost) {
        /** {@code cost} includes {@code freelancerCost}. */
        public Row(String key, String label, int jobs, int jobsWithoutRevenue, BigDecimal revenue, BigDecimal cost, BigDecimal margin,
                   BigDecimal marginPercent, BigDecimal hours, BigDecimal unratedHours, boolean lossMaking) {
            this(key, label, jobs, jobsWithoutRevenue, revenue, cost, margin, marginPercent, hours, unratedHours, lossMaking, BigDecimal.ZERO);
        }
    }
}

package za.co.handyflow.platform.creative.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;

/** Groups per-job money into profitability rows by client, job type or job. Pure. All money excludes VAT. */
public final class CreProfitRules {

    private CreProfitRules() {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public enum GroupBy { CLIENT, TYPE, JOB }

    /** One job's figures. {@code revenue} is null when the job has no quote and no approved scope change. */
    public record JobFacts(UUID id, String title, UUID customerId, String clientName, String jobType, BigDecimal revenue,
                           BigDecimal hours, BigDecimal unratedHours, BigDecimal timeCost, BigDecimal otherCost, BigDecimal freelancerCost) {
        public JobFacts(UUID id, String title, UUID customerId, String clientName, String jobType, BigDecimal revenue,
                        BigDecimal hours, BigDecimal unratedHours, BigDecimal timeCost, BigDecimal otherCost) {
            this(id, title, customerId, clientName, jobType, revenue, hours, unratedHours, timeCost, otherCost, BigDecimal.ZERO);
        }
    }

    /** {@code marginPercent} is null when there is no revenue. */
    public record Row(String key, String label, int jobs, int jobsWithoutRevenue, BigDecimal revenue, BigDecimal cost, BigDecimal margin,
                      BigDecimal marginPercent, BigDecimal hours, BigDecimal unratedHours, boolean lossMaking, BigDecimal freelancerCost) {}

    public static GroupBy parse(String s) {
        if (s == null || s.isBlank()) return GroupBy.CLIENT;
        try {
            return GroupBy.valueOf(s.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** Rows sorted by revenue, largest first, then label. */
    public static List<Row> group(List<JobFacts> jobs, GroupBy by) {
        Map<String, List<JobFacts>> buckets = new LinkedHashMap<>();
        Map<String, String> labels = new HashMap<>();
        for (JobFacts j : jobs) {
            String key = keyOf(j, by);
            buckets.computeIfAbsent(key, k -> new ArrayList<>()).add(j);
            labels.putIfAbsent(key, labelOf(j, by));
        }
        List<Row> rows = new ArrayList<>();
        buckets.forEach((key, list) -> rows.add(row(key, labels.get(key), list)));
        rows.sort(Comparator.comparing(Row::revenue).reversed().thenComparing(Row::label, String.CASE_INSENSITIVE_ORDER));
        return rows;
    }

    public static Row total(List<JobFacts> jobs) {
        return row("total", "Total", jobs);
    }

    private static Row row(String key, String label, List<JobFacts> list) {
        BigDecimal freelancer = BigDecimal.ZERO;
        BigDecimal revenue = BigDecimal.ZERO, time = BigDecimal.ZERO, other = BigDecimal.ZERO, hours = BigDecimal.ZERO, unrated = BigDecimal.ZERO;
        int noRevenue = 0;
        for (JobFacts j : list) {
            if (j.revenue() == null) noRevenue++; else revenue = revenue.add(j.revenue());
            time = time.add(nz(j.timeCost()));
            other = other.add(nz(j.otherCost()));
            freelancer = freelancer.add(nz(j.freelancerCost()));
            hours = hours.add(nz(j.hours()));
            unrated = unrated.add(nz(j.unratedHours()));
        }
        BigDecimal cost = money(time.add(other).add(freelancer));
        BigDecimal rev = money(revenue);
        BigDecimal margin = rev.subtract(cost);
        BigDecimal pct = rev.signum() > 0 ? margin.multiply(HUNDRED).divide(rev, 1, RoundingMode.HALF_UP) : null;
        return new Row(key, label, list.size(), noRevenue, rev, cost, margin, pct, hours, unrated, margin.signum() < 0, money(freelancer));
    }

    private static String keyOf(JobFacts j, GroupBy by) {
        return switch (by) {
            case JOB -> j.id().toString();
            case TYPE -> j.jobType() == null ? "OTHER" : j.jobType();
            case CLIENT -> j.customerId() != null ? "c:" + j.customerId()
                    : "n:" + (j.clientName() == null ? "" : j.clientName().trim().toLowerCase(Locale.ROOT));
        };
    }

    private static String labelOf(JobFacts j, GroupBy by) {
        return switch (by) {
            case JOB -> j.title() + (j.clientName() == null ? "" : " (" + j.clientName() + ")");
            case TYPE -> j.jobType() == null ? "OTHER" : j.jobType();
            case CLIENT -> j.clientName() == null || j.clientName().isBlank() ? "No client" : j.clientName().trim();
        };
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static BigDecimal money(BigDecimal v) { return v.setScale(2, RoundingMode.HALF_UP); }
}

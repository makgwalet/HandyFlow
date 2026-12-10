package za.co.handyflow.platform.auditpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Hours against budget for every engagement of the firm, and hours by person, for a period. Every query is limited to the firm. */
@Service("auditPracticeTimeReportService")
@RequiredArgsConstructor
public class TimeReportService {

    public record EngagementRow(UUID id, String reference, String name, String clientName, String status, BigDecimal budgetHours, BigDecimal budgetFee,
                                BigDecimal hoursInPeriod, BigDecimal billableInPeriod, BigDecimal hoursToDate, Integer usedPercent, boolean overBudget, LocalDate lastEntry) {}
    public record PersonRow(UUID userId, String name, BigDecimal hoursInPeriod, BigDecimal billableInPeriod, int engagements) {}
    public record Report(LocalDate from, LocalDate to, BigDecimal totalHoursInPeriod, BigDecimal totalBillableInPeriod, List<EngagementRow> engagements, List<PersonRow> people) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Report report(TenantId t, LocalDate from, LocalDate to) {
        String problem = TimeReportRules.periodProblem(from, to);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID");
        LocalDate lo = from == null ? TimeReportRules.EARLIEST : from, hi = to == null ? TimeReportRules.LATEST : to;

        List<EngagementRow> rows = jdbc.query("SELECT e.id, e.reference, e.name, c.name, e.status, b.budget_hours, b.budget_fee, "
                        + "COALESCE((SELECT SUM(te.hours) FROM ap_time_entries te WHERE te.tenant_id = e.tenant_id AND te.engagement_id = e.id AND te.work_date BETWEEN ? AND ?), 0), "
                        + "COALESCE((SELECT SUM(te.hours) FROM ap_time_entries te WHERE te.tenant_id = e.tenant_id AND te.engagement_id = e.id AND te.billable AND te.work_date BETWEEN ? AND ?), 0), "
                        + "COALESCE((SELECT SUM(te.hours) FROM ap_time_entries te WHERE te.tenant_id = e.tenant_id AND te.engagement_id = e.id), 0), "
                        + "(SELECT MAX(te.work_date) FROM ap_time_entries te WHERE te.tenant_id = e.tenant_id AND te.engagement_id = e.id) "
                        + "FROM ap_engagements e JOIN ap_clients c ON c.id = e.client_id AND c.tenant_id = e.tenant_id "
                        + "LEFT JOIN ap_engagement_budget b ON b.engagement_id = e.id AND b.tenant_id = e.tenant_id WHERE e.tenant_id = ? ORDER BY e.reference",
                (rs, i) -> {
                    BigDecimal budget = rs.getBigDecimal(6), toDate = rs.getBigDecimal(10);
                    return new EngagementRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), budget, rs.getBigDecimal(7),
                            rs.getBigDecimal(8), rs.getBigDecimal(9), toDate, EngagementWorkRules.usedPercent(toDate, budget), TimeReportRules.overBudget(toDate, budget), rs.getObject(11, LocalDate.class));
                }, lo, hi, lo, hi, t.getValue());

        List<PersonRow> people = jdbc.query("SELECT te.user_id, trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), SUM(te.hours), "
                        + "COALESCE(SUM(te.hours) FILTER (WHERE te.billable), 0), COUNT(DISTINCT te.engagement_id) "
                        + "FROM ap_time_entries te LEFT JOIN users u ON u.id = te.user_id WHERE te.tenant_id = ? AND te.work_date BETWEEN ? AND ? "
                        + "GROUP BY te.user_id, u.first_name, u.last_name ORDER BY 3 DESC",
                (rs, i) -> new PersonRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getInt(5)), t.getValue(), lo, hi);

        BigDecimal total = BigDecimal.ZERO, billable = BigDecimal.ZERO;
        List<EngagementRow> shown = new ArrayList<>(rows);
        for (EngagementRow r : rows) { total = total.add(r.hoursInPeriod()); billable = billable.add(r.billableInPeriod()); }
        return new Report(from, to, total, billable, shown, people);
    }
}

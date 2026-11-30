package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.application.internal.SalesReportRules.GroupBy;
import za.co.handyflow.platform.invoicing.application.internal.SalesReportRules.Line;
import za.co.handyflow.platform.invoicing.application.internal.SalesReportRules.Part;
import za.co.handyflow.platform.invoicing.application.internal.SalesReportRules.Totals;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;

/** What the company sold in a period, net of credit notes. Read-only. */
@Service
@RequiredArgsConstructor
public class SalesReportService {

    private final JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BusinessCalendar calendar;

    public record Report(LocalDate from, LocalDate to, GroupBy groupBy, Totals totals, List<Line> lines) {}

    /** From and to default to the start of the company's year and its today. */
    @Transactional(readOnly = true)
    public Report report(TenantId tenantId, LocalDate from, LocalDate to, GroupBy by) {
        LocalDate today = BusinessCalendar.todayOf(calendar, tenantId);
        LocalDate f = from != null ? from : today.withDayOfYear(1), t = to != null ? to : today;
        String problem = SalesReportRules.problem(f, t);
        if (problem != null) throw new IllegalArgumentException(problem);
        GroupBy g = by != null ? by : GroupBy.MONTH;
        java.sql.Date a = java.sql.Date.valueOf(f), b = java.sql.Date.valueOf(t);
        List<Part> invoiced = jdbc.query(SalesReportRules.invoicedSql(g), (rs, i) -> part(rs), tenantId.getValue(), a, b);
        List<Part> credited = jdbc.query(SalesReportRules.creditedSql(g), (rs, i) -> part(rs), tenantId.getValue(), a, b);
        List<Line> lines = SalesReportRules.merge(g, invoiced, credited);
        return new Report(f, t, g, SalesReportRules.totals(lines), lines);
    }

    private static Part part(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Part(rs.getString("k"), rs.getLong("n"), rs.getBigDecimal("amt"), rs.getBigDecimal("vat"));
    }
}

package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.application.internal.DebtorsRules.Row;
import za.co.handyflow.platform.invoicing.application.internal.DebtorsRules.Totals;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;

/** Who owes the company money, from its open invoices, as at the company's today. Read-only. */
@Service
@RequiredArgsConstructor
public class DebtorsService {

    private final JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BusinessCalendar calendar;

    public record Report(LocalDate asAt, Totals totals, List<Row> rows) {}

    @Transactional(readOnly = true)
    public Report report(TenantId tenantId) {
        LocalDate today = BusinessCalendar.todayOf(calendar, tenantId);
        List<Row> rows = jdbc.query(DebtorsRules.sql(), (rs, i) -> new Row(rs.getObject("customer_id", java.util.UUID.class), rs.getString("walkin_name"), rs.getLong("n"),
                rs.getBigDecimal("cur"), rs.getBigDecimal("d30"), rs.getBigDecimal("d60"), rs.getBigDecimal("d90"), rs.getBigDecimal("d90p"), rs.getBigDecimal("total")),
                java.sql.Date.valueOf(today), tenantId.getValue());
        return new Report(today, DebtorsRules.totals(rows), rows);
    }
}

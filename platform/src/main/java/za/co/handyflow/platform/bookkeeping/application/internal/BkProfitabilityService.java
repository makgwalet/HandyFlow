package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Per client: the hours logged, what they were worth at standard rates, what was billed, left unbilled or written off, and what
 * was invoiced. Time is counted by entry date and invoices by issue date, both inside the chosen range. There are no staff cost
 * figures in Bookkeeping, so this reports revenue and effort, not profit.
 */
@Service
@RequiredArgsConstructor
public class BkProfitabilityService {

    private final JdbcTemplate jdbc;
    private final BkClientAccessService access;

    public record Row(UUID clientId, String clientName, BigDecimal hours, BigDecimal billableHours, BigDecimal timeValue, BigDecimal billedValue,
                      BigDecimal unbilledValue, BigDecimal writtenOffValue, BigDecimal invoiced, BigDecimal realisationPct, BigDecimal revenuePerHour) {}
    public record Report(LocalDate from, LocalDate to, List<Row> rows, Row totals) {}

    @Transactional(readOnly = true)
    public Report report(TenantId tenantId, LocalDate from, LocalDate to) {
        String problem = BkProfitRules.rangeProblem(from, to);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_RANGE");
        List<Row> rows = jdbc.query("""
                SELECT c.id, c.trading_name,
                  COALESCE((SELECT SUM(t.hours) FROM bk_time_entries t WHERE t.client_id = c.id AND t.entry_date BETWEEN ? AND ?), 0),
                  COALESCE((SELECT SUM(t.hours) FROM bk_time_entries t WHERE t.client_id = c.id AND t.billable AND t.entry_date BETWEEN ? AND ?), 0),
                  COALESCE((SELECT SUM(t.hours * t.hourly_rate) FROM bk_time_entries t WHERE t.client_id = c.id AND t.billable AND t.entry_date BETWEEN ? AND ?), 0),
                  COALESCE((SELECT SUM(t.hours * t.hourly_rate) FROM bk_time_entries t WHERE t.client_id = c.id AND t.status = 'BILLED' AND t.entry_date BETWEEN ? AND ?), 0),
                  COALESCE((SELECT SUM(t.hours * t.hourly_rate) FROM bk_time_entries t WHERE t.client_id = c.id AND t.status = 'UNBILLED' AND t.entry_date BETWEEN ? AND ?), 0),
                  COALESCE((SELECT SUM(t.hours * t.hourly_rate) FROM bk_time_entries t WHERE t.client_id = c.id AND t.status = 'WRITTEN_OFF' AND t.entry_date BETWEEN ? AND ?), 0),
                  COALESCE((SELECT SUM(i.subtotal) FROM bk_invoices i WHERE i.client_id = c.id AND i.status NOT IN ('DRAFT', 'VOID', 'CANCELLED') AND i.issue_date BETWEEN ? AND ?), 0)
                  FROM bk_clients c WHERE c.tenant_id = ? AND c.deleted_at IS NULL""",
                (rs, n) -> build(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6),
                        rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getBigDecimal(9)),
                args(from, to, tenantId));
        rows = new ArrayList<>(access.visible(tenantId, rows, Row::clientId));
        rows.removeIf(r -> r.hours().signum() == 0 && r.invoiced().signum() == 0);
        rows.sort(Comparator.comparing(Row::invoiced).reversed().thenComparing(Row::clientName));
        Row t = build(null, "Total", sum(rows, Row::hours), sum(rows, Row::billableHours), sum(rows, Row::timeValue), sum(rows, Row::billedValue),
                sum(rows, Row::unbilledValue), sum(rows, Row::writtenOffValue), sum(rows, Row::invoiced));
        return new Report(from, to, rows, t);
    }

    private static Object[] args(LocalDate from, LocalDate to, TenantId tenantId) {
        Object[] a = new Object[2 * 7 + 1];
        for (int i = 0; i < 7; i++) { a[2 * i] = Date.valueOf(from); a[2 * i + 1] = Date.valueOf(to); }
        a[14] = tenantId.getValue();
        return a;
    }

    private static Row build(UUID id, String name, BigDecimal hours, BigDecimal billable, BigDecimal value, BigDecimal billed, BigDecimal unbilled,
                             BigDecimal writtenOff, BigDecimal invoiced) {
        return new Row(id, name, hours, billable, value, billed, unbilled, writtenOff, invoiced, BkProfitRules.realisationPct(billed, value),
                BkProfitRules.revenuePerHour(invoiced, hours));
    }

    private static BigDecimal sum(List<Row> rows, java.util.function.Function<Row, BigDecimal> f) {
        return rows.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}

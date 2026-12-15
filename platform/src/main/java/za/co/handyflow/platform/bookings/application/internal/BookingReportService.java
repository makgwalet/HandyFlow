package za.co.handyflow.platform.bookings.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookings.domain.model.ReportRules;
import za.co.handyflow.platform.bookings.domain.model.ReportRules.Count;
import za.co.handyflow.platform.bookings.dto.BookingReportResponse;
import za.co.handyflow.platform.bookings.dto.BookingReportResponse.Row;
import za.co.handyflow.platform.bookings.dto.BookingReportResponse.SourceRow;
import za.co.handyflow.platform.bookings.dto.BookingReportResponse.Totals;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read-only numbers for the Bookings report. Every query is scoped by tenant and by the appointment's day. */
@Service
@RequiredArgsConstructor
public class BookingReportService {

    private final JdbcTemplate jdbc;

    private static BigDecimal money(BigDecimal b) { return b == null ? BigDecimal.ZERO : b; }

    @Transactional(readOnly = true)
    public BookingReportResponse report(TenantId tenantId, LocalDate from, LocalDate to) {
        String problem = ReportRules.problem(from, to);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_RANGE");
        UUID t = tenantId.getValue();
        Date f = Date.valueOf(from), e = Date.valueOf(to);

        Map<String, Integer> n = new HashMap<>();
        Map<String, BigDecimal> money = new HashMap<>();
        jdbc.query("SELECT status, count(*) AS n, COALESCE(sum(price),0) AS amount FROM bookings WHERE tenant_id = ? AND booking_date BETWEEN ? AND ? GROUP BY status",
                rs -> { n.put(rs.getString("status"), rs.getInt("n")); money.put(rs.getString("status"), rs.getBigDecimal("amount")); }, t, f, e);
        int total = n.values().stream().mapToInt(Integer::intValue).sum();
        int completed = n.getOrDefault("COMPLETED", 0), noShow = n.getOrDefault("NO_SHOW", 0), cancelled = n.getOrDefault("CANCELLED", 0);
        BigDecimal revenue = money(money.get("COMPLETED"));
        Totals totals = new Totals(total, n.getOrDefault("PENDING", 0), n.getOrDefault("CONFIRMED", 0), n.getOrDefault("IN_PROGRESS", 0), completed, cancelled, noShow,
                ReportRules.noShowPercent(completed, noShow), ReportRules.percent(cancelled, total), revenue, money(money.get("NO_SHOW")), ReportRules.average(revenue, completed));

        String rows = "count(*) FILTER (WHERE b.status <> 'CANCELLED') AS booked, count(*) FILTER (WHERE b.status = 'COMPLETED') AS completed, "
                + "count(*) FILTER (WHERE b.status = 'NO_SHOW') AS no_show, COALESCE(sum(b.price) FILTER (WHERE b.status = 'COMPLETED'), 0) AS revenue, "
                + "COALESCE(sum(b.duration_minutes) FILTER (WHERE b.status <> 'CANCELLED'), 0) AS booked_minutes, "
                + "COALESCE(sum(b.duration_minutes) FILTER (WHERE b.status = 'COMPLETED'), 0) AS completed_minutes";
        RowMapper<Row> map = (rs, i) -> {
            int c = rs.getInt("completed"), ns = rs.getInt("no_show");
            BigDecimal r = rs.getBigDecimal("revenue");
            return new Row(rs.getString("name"), rs.getInt("booked"), c, ns, ReportRules.noShowPercent(c, ns), r,
                    ReportRules.hours(rs.getLong("booked_minutes")), ReportRules.revenuePerHour(r, rs.getLong("completed_minutes")));
        };
        List<Row> byService = jdbc.query("SELECT s.name AS name, " + rows + " FROM bookings b JOIN booking_services s ON s.id = b.service_id "
                + "WHERE b.tenant_id = ? AND b.booking_date BETWEEN ? AND ? GROUP BY s.id, s.name ORDER BY revenue DESC, booked DESC, s.name LIMIT 50", map, t, f, e);
        List<Row> byPerson = jdbc.query("SELECT COALESCE(st.name, 'No one assigned') AS name, " + rows + " FROM bookings b LEFT JOIN booking_staff st ON st.id = b.staff_id "
                + "WHERE b.tenant_id = ? AND b.booking_date BETWEEN ? AND ? GROUP BY st.id, st.name ORDER BY revenue DESC, booked DESC, name LIMIT 50", map, t, f, e);
        List<SourceRow> bySource = jdbc.query("SELECT source, count(*) AS total, count(*) FILTER (WHERE status = 'CANCELLED') AS cancelled FROM bookings "
                + "WHERE tenant_id = ? AND booking_date BETWEEN ? AND ? GROUP BY source ORDER BY source",
                (rs, i) -> new SourceRow(rs.getString("source"), rs.getInt("total"), rs.getInt("cancelled")), t, f, e);

        List<Count> days = jdbc.query("SELECT extract(isodow FROM booking_date)::int AS k, count(*) AS n FROM bookings WHERE tenant_id = ? AND booking_date BETWEEN ? AND ? "
                + "AND status <> 'CANCELLED' GROUP BY 1", (rs, i) -> new Count(rs.getInt("k"), rs.getInt("n")), t, f, e);
        List<Count> hours = jdbc.query("SELECT extract(hour FROM start_time)::int AS k, count(*) AS n FROM bookings WHERE tenant_id = ? AND booking_date BETWEEN ? AND ? "
                + "AND status <> 'CANCELLED' GROUP BY 1", (rs, i) -> new Count(rs.getInt("k"), rs.getInt("n")), t, f, e);
        List<Count> byWeekday = ReportRules.fill(days, 1, 7), byHour = ReportRules.fill(hours, 0, 23);
        return new BookingReportResponse(from, to, totals, byService, byPerson, bySource, byWeekday, byHour, ReportRules.busiest(byWeekday), ReportRules.busiest(byHour));
    }
}

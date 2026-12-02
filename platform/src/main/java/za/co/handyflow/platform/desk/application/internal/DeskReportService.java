package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.desk.domain.model.DeskReportRules;
import za.co.handyflow.platform.desk.domain.model.DeskVisibilitySql;
import za.co.handyflow.platform.desk.dto.DeskReportDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.usage.DeskUsageFacade;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * Desk reports. Every figure only counts tickets the signed-in person may see, so a manager's report and a team member's
 * report differ and confidential tickets never leak into a total. Days are South African days.
 */
@Service
@RequiredArgsConstructor
public class DeskReportService {

    static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    private static final String DAY = "CAST((t.created_at AT TIME ZONE 'UTC') AT TIME ZONE 'Africa/Johannesburg' AS date)";
    private static final String RESOLVED_DAY = "CAST((t.resolved_at AT TIME ZONE 'UTC') AT TIME ZONE 'Africa/Johannesburg' AS date)";

    private final JdbcTemplate jdbc;
    private final DeskUsageFacade usage;

    private static HandyFlowException bad(String m) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, "DESK_INVALID_INPUT"); }

    private static Timestamp start(LocalDate d) { return Timestamp.from(d.atStartOfDay(ZONE).toInstant()); }
    private static Timestamp endExclusive(LocalDate d) { return Timestamp.from(d.plusDays(1).atStartOfDay(ZONE).toInstant()); }

    /** Tenant, not deleted, and visible to the signed-in person. */
    private String where() { return "t.tenant_id = ? AND t.deleted_at IS NULL AND " + DeskVisibilitySql.PREDICATE; }

    private List<Object> base(TenantId tenantId) {
        var v = DeskAccess.viewerOrSystem();
        List<Object> a = new ArrayList<>();
        a.add(tenantId.getValue());
        a.addAll(Arrays.asList(DeskVisibilitySql.args(v.viewAll(), v.confidential(), v.userId())));
        return a;
    }

    private static Object[] args(List<Object> base, Object... more) {
        List<Object> a = new ArrayList<>(base);
        a.addAll(Arrays.asList(more));
        return a.toArray();
    }

    private boolean advancedAllowed(TenantId tenantId) {
        var snap = usage.snapshot(tenantId);
        return snap.features().stream().anyMatch(f -> DeskUsageFacade.FEATURE_ENTERPRISE_REPORTING.equals(f.key()) && f.enabled());
    }

    @Transactional(readOnly = true)
    public Report report(TenantId tenantId, LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(ZONE);
        LocalDate f = from != null ? from : DeskReportRules.defaultFrom(to != null ? to : today);
        LocalDate t = to != null ? to : today;
        String problem = DeskReportRules.periodProblem(f, t, today);
        if (problem != null) throw bad(problem);
        List<Object> base = base(tenantId);
        Timestamp s = start(f), e = endExclusive(t);
        String w = where();

        // Headline numbers
        Map<String, Object> head = jdbc.queryForMap("SELECT "
                + "COUNT(*) FILTER (WHERE t.created_at >= ? AND t.created_at < ?) AS created, "
                + "COUNT(*) FILTER (WHERE t.resolved_at >= ? AND t.resolved_at < ?) AS resolved, "
                + "COUNT(*) FILTER (WHERE t.status NOT IN ('RESOLVED','CLOSED')) AS open_now, "
                + "COUNT(*) FILTER (WHERE t.resolved_at >= ? AND t.resolved_at < ? AND t.sla_breached = FALSE) AS sla_met, "
                + "COUNT(*) FILTER (WHERE t.created_at >= ? AND t.created_at < ? AND t.first_response_breached = TRUE) AS fr_breaches "
                + "FROM desk_tickets t WHERE " + w, prepend(base, s, e, s, e, s, e, s, e));
        long created = num(head.get("created")), resolved = num(head.get("resolved")), openNow = num(head.get("open_now"));
        Integer slaMet = DeskReportRules.percent(num(head.get("sla_met")), resolved);

        // Per day
        Map<LocalDate, Long> createdDay = dayCounts("SELECT " + DAY + " d, COUNT(*) FROM desk_tickets t WHERE " + w
                + " AND t.created_at >= ? AND t.created_at < ? GROUP BY 1", args(base, s, e));
        Map<LocalDate, Long> resolvedDay = dayCounts("SELECT " + RESOLVED_DAY + " d, COUNT(*) FROM desk_tickets t WHERE " + w
                + " AND t.resolved_at >= ? AND t.resolved_at < ? GROUP BY 1", args(base, s, e));
        List<LocalDate> days = new ArrayList<>();
        for (LocalDate d = f; !d.isAfter(t); d = d.plusDays(1)) days.add(d);

        String inPeriod = " AND t.created_at >= ? AND t.created_at < ?";
        List<Count> byPriority = counts("SELECT t.priority, COUNT(*) FROM desk_tickets t WHERE " + w + inPeriod + " GROUP BY 1 ORDER BY 2 DESC", args(base, s, e));
        List<Count> byType = counts("SELECT t.ticket_type, COUNT(*) FROM desk_tickets t WHERE " + w + inPeriod + " GROUP BY 1 ORDER BY 2 DESC", args(base, s, e));
        List<Count> byStatus = counts("SELECT t.status, COUNT(*) FROM desk_tickets t WHERE " + w + inPeriod + " GROUP BY 1 ORDER BY 2 DESC", args(base, s, e));

        // Backlog ageing, as of now
        Map<String, Long> ageMap = new LinkedHashMap<>();
        DeskReportRules.ageingBuckets().forEach(b -> ageMap.put(b, 0L));
        jdbc.query("SELECT GREATEST(0, CAST(EXTRACT(EPOCH FROM (NOW() - t.created_at)) / 86400 AS bigint)) FROM desk_tickets t WHERE " + w
                + " AND t.status NOT IN ('RESOLVED','CLOSED')", rs -> {
            ageMap.merge(DeskReportRules.ageingBucket(rs.getLong(1)), 1L, Long::sum);
        }, args(base));
        List<Ageing> ageing = ageMap.entrySet().stream().map(en -> new Ageing(en.getKey(), en.getValue())).toList();

        boolean adv = advancedAllowed(tenantId);
        Advanced advanced = adv ? advanced(base, s, e) : null;

        return new Report(f, t, created, resolved, openNow, slaMet, num(head.get("fr_breaches")), days,
                DeskReportRules.fillDays(f, t, createdDay), DeskReportRules.fillDays(f, t, resolvedDay),
                byPriority, byType, byStatus, ageing, adv, advanced);
    }

    private Advanced advanced(List<Object> base, Timestamp s, Timestamp e) {
        String w = where();
        Map<String, Object> m = jdbc.queryForMap("SELECT "
                + "AVG(EXTRACT(EPOCH FROM (t.first_response_at - t.created_at)) / 3600) FILTER (WHERE t.created_at >= ? AND t.created_at < ? AND t.first_response_at IS NOT NULL) AS fr, "
                + "AVG(EXTRACT(EPOCH FROM (t.resolved_at - t.created_at)) / 3600) FILTER (WHERE t.resolved_at >= ? AND t.resolved_at < ?) AS res, "
                + "PERCENTILE_CONT(0.5) WITHIN GROUP (ORDER BY EXTRACT(EPOCH FROM (t.resolved_at - t.created_at)) / 3600) FILTER (WHERE t.resolved_at >= ? AND t.resolved_at < ?) AS med "
                + "FROM desk_tickets t WHERE " + w, prepend(base, s, e, s, e, s, e));
        List<Object> csatBase = base;
        Map<String, Object> c = jdbc.queryForMap("SELECT AVG(c.rating) AS avg, COUNT(*) AS n FROM desk_csat c JOIN desk_tickets t ON t.id = c.ticket_id WHERE "
                + w + " AND c.rated_at >= ? AND c.rated_at < ?", args(csatBase, s, e));
        List<CategoryRow> cats = jdbc.query("SELECT COALESCE(k.name, 'No category'), COUNT(*), "
                        + "AVG(EXTRACT(EPOCH FROM (t.resolved_at - t.created_at)) / 3600) FILTER (WHERE t.resolved_at >= ? AND t.resolved_at < ?) "
                        + "FROM desk_tickets t LEFT JOIN desk_categories k ON k.id = t.category_id WHERE " + w
                        + " AND t.created_at >= ? AND t.created_at < ? GROUP BY 1 ORDER BY 2 DESC LIMIT 20",
                (rs, i) -> new CategoryRow(rs.getString(1), rs.getLong(2), DeskReportRules.hours(rs.getObject(3) == null ? null : rs.getDouble(3))),
                prependAround(base, new Object[]{s, e}, new Object[]{s, e}));
        List<AgentRow> agents = jdbc.query("SELECT COALESCE(u.first_name || ' ' || u.last_name, 'Unassigned'), "
                        + "COUNT(*) FILTER (WHERE t.status NOT IN ('RESOLVED','CLOSED')), "
                        + "COUNT(*) FILTER (WHERE t.resolved_at >= ? AND t.resolved_at < ?), "
                        + "AVG(EXTRACT(EPOCH FROM (t.resolved_at - t.created_at)) / 3600) FILTER (WHERE t.resolved_at >= ? AND t.resolved_at < ?) "
                        + "FROM desk_tickets t LEFT JOIN users u ON u.id = t.assigned_to WHERE " + w + " GROUP BY 1 "
                        + "HAVING COUNT(*) FILTER (WHERE t.status NOT IN ('RESOLVED','CLOSED')) > 0 OR COUNT(*) FILTER (WHERE t.resolved_at >= ? AND t.resolved_at < ?) > 0 "
                        + "ORDER BY 2 DESC LIMIT 50",
                (rs, i) -> new AgentRow(rs.getString(1), rs.getLong(2), rs.getLong(3), DeskReportRules.hours(rs.getObject(4) == null ? null : rs.getDouble(4))),
                prependAround(base, new Object[]{s, e, s, e}, new Object[]{s, e}));
        return new Advanced(dbl(m.get("fr")), dbl(m.get("res")), dbl(m.get("med")),
                c.get("avg") == null ? null : Math.round(((Number) c.get("avg")).doubleValue() * 10.0) / 10.0, num(c.get("n")), cats, agents);
    }

    /** The people's tickets as CSV rows for the period (created in it). Needs the Enterprise reporting feature. */
    @Transactional(readOnly = true)
    public String csv(TenantId tenantId, LocalDate from, LocalDate to) {
        usage.requireFeature(tenantId, DeskUsageFacade.FEATURE_ENTERPRISE_REPORTING);
        LocalDate today = LocalDate.now(ZONE);
        LocalDate f = from != null ? from : DeskReportRules.defaultFrom(to != null ? to : today);
        LocalDate t = to != null ? to : today;
        String problem = DeskReportRules.periodProblem(f, t, today);
        if (problem != null) throw bad(problem);
        List<Object> base = base(tenantId);
        List<String> lines = new ArrayList<>();
        boolean[] overflow = {false};
        lines.add(DeskReportRules.csvRow(List.of("Ticket", "Type", "Subject", "Status", "Priority", "Category", "Assigned to", "Created", "Resolved", "SLA breached")));
        jdbc.query("SELECT t.ticket_number, t.ticket_type, t.subject, t.status, t.priority, COALESCE(k.name, ''), COALESCE(u.first_name || ' ' || u.last_name, ''), "
                        + "t.created_at, t.resolved_at, t.sla_breached FROM desk_tickets t LEFT JOIN desk_categories k ON k.id = t.category_id "
                        + "LEFT JOIN users u ON u.id = t.assigned_to WHERE " + where() + " AND t.created_at >= ? AND t.created_at < ? "
                        + "ORDER BY t.created_at LIMIT " + (DeskReportRules.MAX_CSV_ROWS + 1),
                rs -> {
                    if (lines.size() - 1 >= DeskReportRules.MAX_CSV_ROWS) { overflow[0] = true; return; }
                    lines.add(DeskReportRules.csvRow(List.of(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5),
                            rs.getString(6), rs.getString(7), iso(rs.getTimestamp(8)), iso(rs.getTimestamp(9)), rs.getBoolean(10) ? "Yes" : "No")));
                }, args(base, start(f), endExclusive(t)));
        if (overflow[0]) {
            throw new HandyFlowException("That period has more than " + DeskReportRules.MAX_CSV_ROWS + " tickets. Choose a shorter period.",
                    HttpStatus.CONFLICT, "DESK_REPORT_TOO_LARGE");
        }
        return String.join("\r\n", lines) + "\r\n";
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static String iso(Timestamp ts) { return ts == null ? "" : ts.toInstant().toString(); }
    private static long num(Object o) { return o == null ? 0 : ((Number) o).longValue(); }
    private static Double dbl(Object o) { return o == null ? null : DeskReportRules.hours(((Number) o).doubleValue()); }

    /** Extra values first, then the base values: for SELECT lists that carry placeholders before the WHERE. */
    private static Object[] prepend(List<Object> base, Object... first) {
        List<Object> a = new ArrayList<>(Arrays.asList(first));
        a.addAll(base);
        return a.toArray();
    }

    /** Values before the WHERE, the base values, then values after it. */
    private static Object[] prependAround(List<Object> base, Object[] before, Object[] after) {
        List<Object> a = new ArrayList<>(Arrays.asList(before));
        a.addAll(base);
        a.addAll(Arrays.asList(after));
        return a.toArray();
    }

    private Map<LocalDate, Long> dayCounts(String sql, Object[] a) {
        Map<LocalDate, Long> m = new HashMap<>();
        jdbc.query(sql, rs -> { m.put(rs.getDate(1).toLocalDate(), rs.getLong(2)); }, a);
        return m;
    }

    private List<Count> counts(String sql, Object[] a) {
        List<Count> r = jdbc.query(sql, (rs, i) -> new Count(rs.getString(1), rs.getLong(2)), a);
        return r == null ? List.of() : r;
    }
}

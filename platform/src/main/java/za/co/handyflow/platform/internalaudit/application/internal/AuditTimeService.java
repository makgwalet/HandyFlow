package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The audit time log (V1152) and planned against worked days. */
@Service
@RequiredArgsConstructor
public class AuditTimeService {

    public record Entry(UUID id, UUID userId, String name, String workDate, BigDecimal hours, String note) {}
    public record Worked(UUID engagementId, String engagementName, BigDecimal hours, BigDecimal days, List<Entry> entries) {}
    public record PersonRow(UUID userId, String name, BigDecimal plannedDays, BigDecimal workedDays, String load) {}
    public record EntryRow(UUID entryId, String area, UUID engagementId, String engagementName, BigDecimal plannedDays, BigDecimal workedDays, String load, List<PersonRow> people) {}
    public record YearView(int year, List<EntryRow> entries, String notice) {}

    static final String NOTICE = "Days worked come from the time people log here, at 8 hours to a day. Over means more than 10% above the planned days. It is a figure to look at, not a verdict.";

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    private String status(UUID t, UUID engagementId) {
        List<String> s = jdbc.queryForList("SELECT status FROM audit_engagements WHERE tenant_id = ? AND id = ?", String.class, t, engagementId);
        if (s.isEmpty()) throw new ResourceNotFoundException("AuditEngagement", engagementId.toString());
        return s.get(0);
    }

    @Transactional(readOnly = true)
    public Worked forEngagement(TenantId tenant, UUID engagementId) {
        UUID t = tenant.getValue();
        status(t, engagementId);
        List<Entry> entries = jdbc.query("""
                SELECT x.id, x.user_id, COALESCE(NULLIF(trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')), ''), 'Unknown'), x.work_date::text, x.hours, x.note
                  FROM audit_time_entries x LEFT JOIN users u ON u.id = x.user_id WHERE x.tenant_id = ? AND x.engagement_id = ? ORDER BY x.work_date DESC, x.created_at DESC LIMIT 500""",
                (rs, i) -> new Entry((UUID) rs.getObject(1), (UUID) rs.getObject(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6)), t, engagementId);
        BigDecimal hours = jdbc.queryForObject("SELECT COALESCE(sum(hours), 0) FROM audit_time_entries WHERE tenant_id = ? AND engagement_id = ?", BigDecimal.class, t, engagementId);
        String name = jdbc.queryForObject("SELECT name FROM audit_engagements WHERE id = ?", String.class, engagementId);
        return new Worked(engagementId, name, hours, TimeRules.days(hours), entries);
    }

    @Transactional
    public Worked log(TenantId tenant, UUID engagementId, LocalDate workDate, BigDecimal hours, String note, UUID by, LocalDate today) {
        UUID t = tenant.getValue();
        String st = status(t, engagementId);
        BigDecimal already = workDate == null ? BigDecimal.ZERO : jdbc.queryForObject("SELECT COALESCE(sum(hours), 0) FROM audit_time_entries WHERE tenant_id = ? AND user_id = ? AND work_date = ?", BigDecimal.class, t, by, workDate);
        String problem = TimeRules.entryProblem(hours, workDate, today, st, already);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, TimeRules.CODE);
        String n = note == null || note.isBlank() ? null : note.trim().substring(0, Math.min(300, note.trim().length()));
        UUID id = jdbc.queryForObject("INSERT INTO audit_time_entries (tenant_id, engagement_id, user_id, work_date, hours, note) VALUES (?,?,?,?,?,?) RETURNING id", UUID.class, t, engagementId, by, workDate, hours, n);
        trail.record(tenant, "AUDIT_TIME_LOGGED", "AUDIT_ENGAGEMENT", engagementId, null, Map.of("entryId", id.toString(), "hours", hours.toPlainString(), "date", workDate.toString()));
        return forEngagement(tenant, engagementId);
    }

    @Transactional
    public Worked remove(TenantId tenant, UUID engagementId, UUID entryId, UUID by, LocalDate today) {
        UUID t = tenant.getValue();
        var rows = jdbc.queryForList("SELECT user_id, work_date, hours FROM audit_time_entries WHERE tenant_id = ? AND engagement_id = ? AND id = ?", t, engagementId, entryId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("AuditTimeEntry", entryId.toString());
        var r = rows.get(0);
        LocalDate date = ((java.sql.Date) r.get("work_date")).toLocalDate();
        String problem = TimeRules.removeProblem(by != null && by.equals(r.get("user_id")), date, today, status(t, engagementId));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, TimeRules.CODE);
        jdbc.update("DELETE FROM audit_time_entries WHERE id = ?", entryId);
        trail.record(tenant, "AUDIT_TIME_REMOVED", "AUDIT_ENGAGEMENT", engagementId, Map.of("entryId", entryId.toString(), "hours", String.valueOf(r.get("hours")), "date", date.toString()), null);
        return forEngagement(tenant, engagementId);
    }

    /** Planned days against days worked, for each plan entry of a year that has an engagement raised from it. */
    @Transactional(readOnly = true)
    public YearView year(TenantId tenant, int year) {
        UUID t = tenant.getValue();
        Map<UUID, String> names = new java.util.HashMap<>();
        jdbc.query("SELECT id, COALESCE(NULLIF(trim(coalesce(first_name,'') || ' ' || coalesce(last_name,'')), ''), 'Unknown') FROM users WHERE tenant_id = ?", rs -> { names.put((UUID) rs.getObject(1), rs.getString(2)); }, t);
        Map<UUID, Map<UUID, BigDecimal>> planned = new java.util.HashMap<>();
        jdbc.query("SELECT a.plan_entry_id, a.user_id, a.days FROM audit_plan_allocations a JOIN audit_plan_entries e ON e.id = a.plan_entry_id JOIN audit_annual_plans p ON p.id = e.plan_id WHERE a.tenant_id = ? AND p.plan_year = ?",
                rs -> { planned.computeIfAbsent((UUID) rs.getObject(1), k -> new java.util.LinkedHashMap<>()).put((UUID) rs.getObject(2), rs.getBigDecimal(3)); }, t, year);
        Map<UUID, Map<UUID, BigDecimal>> worked = new java.util.HashMap<>();
        jdbc.query("SELECT engagement_id, user_id, sum(hours) FROM audit_time_entries WHERE tenant_id = ? GROUP BY engagement_id, user_id",
                rs -> { worked.computeIfAbsent((UUID) rs.getObject(1), k -> new java.util.LinkedHashMap<>()).put((UUID) rs.getObject(2), rs.getBigDecimal(3)); }, t);
        List<EntryRow> rows = new java.util.ArrayList<>();
        jdbc.query("""
                SELECT e.id, u.name, g.id, g.name FROM audit_plan_entries e JOIN audit_annual_plans p ON p.id = e.plan_id JOIN audit_universe_entries u ON u.id = e.universe_entry_id
                  JOIN audit_engagements g ON g.plan_entry_id = e.id AND g.tenant_id = e.tenant_id WHERE e.tenant_id = ? AND p.plan_year = ? ORDER BY u.name, g.name""",
                rs -> {
                    UUID entry = (UUID) rs.getObject(1), eng = (UUID) rs.getObject(3);
                    Map<UUID, BigDecimal> plan = planned.getOrDefault(entry, Map.of()), done = worked.getOrDefault(eng, Map.of());
                    java.util.Set<UUID> people = new java.util.LinkedHashSet<>(plan.keySet());
                    people.addAll(done.keySet());
                    List<PersonRow> ps = new java.util.ArrayList<>();
                    BigDecimal planTotal = BigDecimal.ZERO, hourTotal = BigDecimal.ZERO;
                    for (UUID u : people) {
                        BigDecimal pd = plan.getOrDefault(u, BigDecimal.ZERO), h = done.getOrDefault(u, BigDecimal.ZERO);
                        planTotal = planTotal.add(pd); hourTotal = hourTotal.add(h);
                        ps.add(new PersonRow(u, names.getOrDefault(u, "Unknown"), pd, TimeRules.days(h), TimeRules.load(pd, h).name()));
                    }
                    rows.add(new EntryRow(entry, rs.getString(2), eng, rs.getString(4), planTotal, TimeRules.days(hourTotal), TimeRules.load(planTotal, hourTotal).name(), ps));
                }, t, year);
        return new YearView(year, rows, NOTICE);
    }
}

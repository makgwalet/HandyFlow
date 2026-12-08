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
import java.util.*;

/** Auditor capacity, plan-entry budgets and allocations for a plan year, with an over/under view (V1139). */
@Service
@RequiredArgsConstructor
public class AuditCapacityService {
    public record AllocationView(UUID userId, String name, BigDecimal days) {}
    public record EntryView(UUID entryId, String area, Integer quarter, String status, BigDecimal budgetDays, BigDecimal allocatedDays, String load, List<AllocationView> allocations) {}
    public record AuditorView(UUID userId, String name, BigDecimal availableDays, String note, BigDecimal allocatedDays, BigDecimal remainingDays, String load) {}
    public record Totals(BigDecimal available, BigDecimal budgeted, BigDecimal allocated, int overAllocated, int unstaffed, int withoutBudget) {}
    public record Person(UUID userId, String name) {}
    public record StaffingRow(UUID entryId, String area, UUID engagementId, String engagementName, String engagementStatus, List<Person> plannedNotAssigned, List<Person> assignedNotPlanned, boolean matches) {}
    public record StaffingView(int year, List<StaffingRow> rows, int differing, int entriesWithoutEngagement, int entriesWithoutAllocations) {}
    public record View(int year, boolean planExists, Totals totals, List<AuditorView> auditors, List<EntryView> entries) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    private static BigDecimal n(BigDecimal b) { return b == null ? BigDecimal.ZERO : b; }

    @Transactional(readOnly = true)
    public View view(TenantId tenant, int year) {
        UUID t = tenant.getValue();
        Map<UUID, String> names = new HashMap<>();
        jdbc.query("SELECT id, COALESCE(NULLIF(trim(coalesce(first_name,'') || ' ' || coalesce(last_name,'')), ''), 'Unknown') FROM users WHERE tenant_id = ?",
                rs -> { names.put((UUID) rs.getObject(1), rs.getString(2)); }, t);
        boolean plan = !jdbc.queryForList("SELECT 1 FROM audit_annual_plans WHERE tenant_id = ? AND plan_year = ?", Integer.class, t, year).isEmpty();

        Map<UUID, List<AllocationView>> allocs = new HashMap<>();
        jdbc.query("""
                SELECT a.plan_entry_id, a.user_id, a.days FROM audit_plan_allocations a JOIN audit_plan_entries e ON e.id = a.plan_entry_id JOIN audit_annual_plans p ON p.id = e.plan_id
                 WHERE a.tenant_id = ? AND p.plan_year = ? ORDER BY a.days DESC""",
                rs -> { UUID u = (UUID) rs.getObject(2); allocs.computeIfAbsent((UUID) rs.getObject(1), k -> new ArrayList<>()).add(new AllocationView(u, names.getOrDefault(u, "Unknown"), rs.getBigDecimal(3))); }, t, year);

        List<EntryView> entries = jdbc.query("""
                SELECT e.id, u.name, e.planned_quarter, e.status, f.budget_days FROM audit_plan_entries e JOIN audit_annual_plans p ON p.id = e.plan_id
                  JOIN audit_universe_entries u ON u.id = e.universe_entry_id LEFT JOIN audit_plan_entry_effort f ON f.plan_entry_id = e.id
                 WHERE e.tenant_id = ? AND p.plan_year = ? ORDER BY e.planned_quarter NULLS LAST, u.name""",
                (rs, i) -> {
                    UUID id = (UUID) rs.getObject(1);
                    List<AllocationView> a = allocs.getOrDefault(id, List.of());
                    BigDecimal sum = a.stream().map(AllocationView::days).reduce(BigDecimal.ZERO, BigDecimal::add), budget = rs.getBigDecimal(5);
                    return new EntryView(id, rs.getString(2), (Integer) rs.getObject(3), rs.getString(4), budget, sum, CapacityRules.entryStatus(budget, sum), a);
                }, t, year);

        Map<UUID, BigDecimal> perUser = new LinkedHashMap<>();
        for (EntryView e : entries) for (AllocationView a : e.allocations()) perUser.merge(a.userId(), a.days(), BigDecimal::add);
        Map<UUID, Object[]> cap = new LinkedHashMap<>();
        jdbc.query("SELECT user_id, available_days, note FROM audit_auditor_capacity WHERE tenant_id = ? AND plan_year = ?", rs -> { cap.put((UUID) rs.getObject(1), new Object[]{rs.getBigDecimal(2), rs.getString(3)}); }, t, year);
        Set<UUID> ids = new LinkedHashSet<>(cap.keySet()); ids.addAll(perUser.keySet());
        List<AuditorView> auditors = new ArrayList<>();
        for (UUID u : ids) {
            Object[] c = cap.get(u);
            BigDecimal avail = c == null ? null : (BigDecimal) c[0], used = perUser.getOrDefault(u, BigDecimal.ZERO);
            auditors.add(new AuditorView(u, names.getOrDefault(u, "Unknown"), avail, c == null ? null : (String) c[1], used, avail == null ? null : avail.subtract(used), CapacityRules.loadStatus(avail, used)));
        }
        auditors.sort(Comparator.comparing(AuditorView::name));

        BigDecimal available = auditors.stream().map(a -> n(a.availableDays())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal budgeted = entries.stream().map(e -> n(e.budgetDays())).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal allocated = entries.stream().map(EntryView::allocatedDays).reduce(BigDecimal.ZERO, BigDecimal::add);
        Totals totals = new Totals(available, budgeted, allocated, (int) auditors.stream().filter(a -> "OVER".equals(a.load())).count(),
                (int) entries.stream().filter(e -> "UNSTAFFED".equals(e.load())).count(), (int) entries.stream().filter(e -> "NO_BUDGET".equals(e.load())).count());
        return new View(year, plan, totals, auditors, entries);
    }

    /** For each engagement raised from this year's plan entries: who was allocated days but is not assigned, and who is assigned but was not allocated. Read only. */
    @Transactional(readOnly = true)
    public StaffingView staffing(TenantId tenant, int year) {
        UUID t = tenant.getValue();
        Map<UUID, String> names = new HashMap<>();
        jdbc.query("SELECT id, COALESCE(NULLIF(trim(coalesce(first_name,'') || ' ' || coalesce(last_name,'')), ''), 'Unknown') FROM users WHERE tenant_id = ?",
                rs -> { names.put((UUID) rs.getObject(1), rs.getString(2)); }, t);
        Map<UUID, List<UUID>> allocated = new HashMap<>();
        jdbc.query("""
                SELECT a.plan_entry_id, a.user_id FROM audit_plan_allocations a JOIN audit_plan_entries e ON e.id = a.plan_entry_id JOIN audit_annual_plans p ON p.id = e.plan_id
                 WHERE a.tenant_id = ? AND p.plan_year = ? ORDER BY a.days DESC""",
                rs -> { allocated.computeIfAbsent((UUID) rs.getObject(1), k -> new ArrayList<>()).add((UUID) rs.getObject(2)); }, t, year);
        Map<UUID, List<UUID>> assigned = new HashMap<>();
        jdbc.query("SELECT engagement_id, user_id FROM audit_engagement_assignments WHERE tenant_id = ? ORDER BY assigned_at",
                rs -> { assigned.computeIfAbsent((UUID) rs.getObject(1), k -> new ArrayList<>()).add((UUID) rs.getObject(2)); }, t);
        List<StaffingRow> rows = new ArrayList<>();
        Set<UUID> withEngagement = new HashSet<>();
        jdbc.query("""
                SELECT e.id, u.name, g.id, g.name, g.status FROM audit_plan_entries e JOIN audit_annual_plans p ON p.id = e.plan_id JOIN audit_universe_entries u ON u.id = e.universe_entry_id
                  JOIN audit_engagements g ON g.plan_entry_id = e.id AND g.tenant_id = e.tenant_id
                 WHERE e.tenant_id = ? AND p.plan_year = ? ORDER BY u.name, g.name""",
                rs -> {
                    UUID entry = (UUID) rs.getObject(1), eng = (UUID) rs.getObject(3);
                    withEngagement.add(entry);
                    List<UUID> plan = allocated.getOrDefault(entry, List.of());
                    if (!StaffingRules.comparable(plan)) return;
                    StaffingRules.Gap gap = StaffingRules.compare(plan, assigned.getOrDefault(eng, List.of()));
                    rows.add(new StaffingRow(entry, rs.getString(2), eng, rs.getString(4), rs.getString(5),
                            gap.plannedNotAssigned().stream().map(u -> new Person(u, names.getOrDefault(u, "Unknown"))).toList(),
                            gap.assignedNotPlanned().stream().map(u -> new Person(u, names.getOrDefault(u, "Unknown"))).toList(), gap.matches()));
                }, t, year);
        int entries = jdbc.queryForObject("SELECT count(*) FROM audit_plan_entries e JOIN audit_annual_plans p ON p.id = e.plan_id WHERE e.tenant_id = ? AND p.plan_year = ?", Integer.class, t, year);
        int withoutAlloc = (int) withEngagement.stream().filter(e -> !StaffingRules.comparable(allocated.get(e))).count();
        return new StaffingView(year, rows, (int) rows.stream().filter(r -> !r.matches()).count(), entries - withEngagement.size(), withoutAlloc);
    }

    private void bad(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, CapacityRules.INVALID_CODE); }

    private UUID entryYearCheck(UUID t, UUID entryId) {
        if (jdbc.queryForList("SELECT 1 FROM audit_plan_entries WHERE tenant_id = ? AND id = ?", Integer.class, t, entryId).isEmpty())
            throw new ResourceNotFoundException("AuditPlanEntry", entryId.toString());
        return entryId;
    }

    private void requireUser(UUID t, UUID userId) {
        if (jdbc.queryForList("SELECT 1 FROM users WHERE tenant_id = ? AND id = ?", Integer.class, t, userId).isEmpty())
            throw new ResourceNotFoundException("User", userId.toString());
    }

    @Transactional
    public View setAvailable(TenantId tenant, int year, UUID userId, BigDecimal days, String note, UUID by) {
        UUID t = tenant.getValue();
        bad(CapacityRules.daysProblem(days, CapacityRules.MAX_AVAILABLE, true));
        if (year < 2000 || year > 2200) bad("Give a plan year between 2000 and 2200.");
        requireUser(t, userId);
        String clean = note == null || note.isBlank() ? null : note.trim();
        if (clean != null && clean.length() > 300) bad("The note can be up to 300 characters.");
        List<BigDecimal> was = jdbc.queryForList("SELECT available_days FROM audit_auditor_capacity WHERE tenant_id = ? AND user_id = ? AND plan_year = ?", BigDecimal.class, t, userId, year);
        jdbc.update("INSERT INTO audit_auditor_capacity (tenant_id, user_id, plan_year, available_days, note, updated_by, updated_at) VALUES (?, ?, ?, ?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id, user_id, plan_year) DO UPDATE SET available_days = EXCLUDED.available_days, note = EXCLUDED.note, updated_by = EXCLUDED.updated_by, updated_at = now()", t, userId, year, days, clean, by);
        trail.record(tenant, "AUDIT_CAPACITY_SET", "AUDIT_CAPACITY", userId, Map.of("year", year, "availableDays", was.isEmpty() ? "none" : was.get(0).toPlainString()), Map.of("year", year, "availableDays", days.toPlainString()));
        return view(tenant, year);
    }

    private int yearOf(UUID t, UUID entryId) {
        return jdbc.queryForObject("SELECT p.plan_year FROM audit_plan_entries e JOIN audit_annual_plans p ON p.id = e.plan_id WHERE e.tenant_id = ? AND e.id = ?", Integer.class, t, entryId);
    }

    /** A budget of null clears it. */
    @Transactional
    public View setBudget(TenantId tenant, UUID entryId, BigDecimal days, UUID by) {
        UUID t = tenant.getValue();
        entryYearCheck(t, entryId);
        if (days != null) bad(CapacityRules.daysProblem(days, CapacityRules.MAX_BUDGET, true));
        List<BigDecimal> was = jdbc.queryForList("SELECT budget_days FROM audit_plan_entry_effort WHERE plan_entry_id = ?", BigDecimal.class, entryId);
        if (days == null) jdbc.update("DELETE FROM audit_plan_entry_effort WHERE tenant_id = ? AND plan_entry_id = ?", t, entryId);
        else jdbc.update("INSERT INTO audit_plan_entry_effort (tenant_id, plan_entry_id, budget_days, updated_by, updated_at) VALUES (?, ?, ?, ?, now()) "
                + "ON CONFLICT (plan_entry_id) DO UPDATE SET budget_days = EXCLUDED.budget_days, updated_by = EXCLUDED.updated_by, updated_at = now()", t, entryId, days, by);
        trail.record(tenant, "AUDIT_PLAN_BUDGET_SET", "AUDIT_PLAN_ENTRY", entryId, Map.of("budgetDays", was.isEmpty() ? "none" : was.get(0).toPlainString()), Map.of("budgetDays", days == null ? "none" : days.toPlainString()));
        return view(tenant, yearOf(t, entryId));
    }

    /** Days of 0 or null remove the allocation. */
    @Transactional
    public View setAllocation(TenantId tenant, UUID entryId, UUID userId, BigDecimal days, UUID by) {
        UUID t = tenant.getValue();
        entryYearCheck(t, entryId);
        requireUser(t, userId);
        boolean remove = days == null || days.signum() == 0;
        if (!remove) bad(CapacityRules.daysProblem(days, CapacityRules.MAX_AVAILABLE, false));
        List<BigDecimal> was = jdbc.queryForList("SELECT days FROM audit_plan_allocations WHERE plan_entry_id = ? AND user_id = ?", BigDecimal.class, entryId, userId);
        if (remove) jdbc.update("DELETE FROM audit_plan_allocations WHERE tenant_id = ? AND plan_entry_id = ? AND user_id = ?", t, entryId, userId);
        else jdbc.update("INSERT INTO audit_plan_allocations (tenant_id, plan_entry_id, user_id, days, updated_by, updated_at) VALUES (?, ?, ?, ?, ?, now()) "
                + "ON CONFLICT (plan_entry_id, user_id) DO UPDATE SET days = EXCLUDED.days, updated_by = EXCLUDED.updated_by, updated_at = now()", t, entryId, userId, days, by);
        trail.record(tenant, "AUDIT_PLAN_ALLOCATION_SET", "AUDIT_PLAN_ENTRY", entryId, Map.of("userId", userId.toString(), "days", was.isEmpty() ? "none" : was.get(0).toPlainString()),
                Map.of("userId", userId.toString(), "days", remove ? "none" : days.toPlainString()));
        return view(tenant, yearOf(t, entryId));
    }
}

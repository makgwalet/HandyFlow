package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.LeaveRules;
import za.co.handyflow.platform.hr.domain.model.ParentalPoolRules;
import za.co.handyflow.platform.hr.dto.LeaveAdjustmentRequest;
import za.co.handyflow.platform.hr.dto.ParentalPoolDtos;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Parental leave shared between two parents (HR audit 2.6). HR sets a pool of days for a family and a share for each of up to two employees; "Put on balance"
 * then posts an ordinary dated PARENTAL adjustment to the leave ledger for the share not yet there. No statutory figure is held: the pool is HR's number.
 * Every step is kept with who and why in a history that cannot be edited. Nothing changes a balance until days are put on it.
 */
@Service
@RequiredArgsConstructor
public class ParentalPoolService {

    static final String NOTE = "HR sets the pool of days for the family from your company's rule or agreement; nothing is built in. A share only reaches a person's parental leave balance when you press \"Put on balance\". "
            + "Do not put a child's name or any ID number in the label. Ask your labour adviser how many days a family may share.";

    private final JdbcTemplate jdbc;
    private final LeaveService leaveService;

    @Transactional(readOnly = true)
    public ParentalPoolDtos.View view(TenantId tenantId) {
        List<ParentalPoolDtos.Pool> pools = new ArrayList<>();
        jdbc.query("SELECT id, label, total_days, status FROM hr_parental_pools WHERE tenant_id = ? ORDER BY (status = 'ACTIVE') DESC, created_at DESC LIMIT 200", rs -> {
            UUID id = rs.getObject("id", UUID.class);
            List<ParentalPoolDtos.Member> members = new ArrayList<>();
            BigDecimal[] sum = {BigDecimal.ZERO};
            jdbc.query("""
                    SELECT m.employee_id, m.allocated_days, m.applied_days, e.first_name, e.last_name, e.employee_number
                    FROM hr_parental_pool_members m LEFT JOIN hr_employees e ON e.id = m.employee_id AND e.tenant_id = m.tenant_id
                    WHERE m.tenant_id = ? AND m.pool_id = ? ORDER BY e.last_name, e.first_name""", r2 -> {
                BigDecimal allocated = r2.getBigDecimal("allocated_days"), applied = r2.getBigDecimal("applied_days");
                sum[0] = sum[0].add(allocated);
                String first = r2.getString("first_name"), last = r2.getString("last_name");
                members.add(new ParentalPoolDtos.Member(r2.getObject("employee_id", UUID.class), ((first == null ? "" : first + " ") + (last == null ? "(not found)" : last)).trim(),
                        r2.getString("employee_number"), allocated, applied, ParentalPoolRules.toApply(allocated, applied)));
            }, tenantId.getValue(), id);
            BigDecimal total = rs.getBigDecimal("total_days");
            pools.add(new ParentalPoolDtos.Pool(id, rs.getString("label"), total, sum[0], ParentalPoolRules.left(total, sum[0]), rs.getString("status"), members));
        }, tenantId.getValue());
        return new ParentalPoolDtos.View(pools, NOTE);
    }

    @Transactional(readOnly = true)
    public List<ParentalPoolDtos.Event> history(TenantId tenantId, UUID poolId) {
        return jdbc.query("SELECT action, detail, reason, changed_at FROM hr_parental_pool_history WHERE tenant_id = ? AND pool_id = ? ORDER BY changed_at, id",
                (rs, i) -> new ParentalPoolDtos.Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toLocalDateTime()), tenantId.getValue(), poolId);
    }

    @Transactional
    public UUID create(TenantId tenantId, ParentalPoolDtos.CreateRequest req, UUID actor) {
        who(actor);
        check(ParentalPoolRules.labelProblem(req.label()));
        check(ParentalPoolRules.totalProblem(req.totalDays()));
        check(ParentalPoolRules.reasonProblem(req.reason()));
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO hr_parental_pools (id, tenant_id, label, total_days, created_by) VALUES (?, ?, ?, ?, ?)", id, tenantId.getValue(), req.label().trim(), req.totalDays(), actor);
        log(tenantId, id, null, "CREATED", "Pool of " + req.totalDays().stripTrailingZeros().toPlainString() + " days", req.reason(), actor);
        return id;
    }

    @Transactional
    public void setTotal(TenantId tenantId, UUID poolId, ParentalPoolDtos.TotalRequest req, UUID actor) {
        who(actor);
        Pool p = lock(tenantId, poolId);
        check(ParentalPoolRules.totalProblem(req.totalDays()));
        check(ParentalPoolRules.reasonProblem(req.reason()));
        check(ParentalPoolRules.lowerTotalProblem(req.totalDays(), allocated(tenantId, poolId)));
        jdbc.update("UPDATE hr_parental_pools SET total_days = ? WHERE tenant_id = ? AND id = ?", req.totalDays(), tenantId.getValue(), poolId);
        log(tenantId, poolId, null, "TOTAL", "Pool changed from " + p.total.stripTrailingZeros().toPlainString() + " to " + req.totalDays().stripTrailingZeros().toPlainString() + " days", req.reason(), actor);
    }

    @Transactional
    public void allocate(TenantId tenantId, UUID poolId, ParentalPoolDtos.AllocateRequest req, UUID actor) {
        who(actor);
        Pool p = lock(tenantId, poolId);
        if (req.employeeId() == null) throw new IllegalArgumentException("Choose the employee.");
        check(ParentalPoolRules.reasonProblem(req.reason()));
        if (count("SELECT count(*) FROM hr_employees WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", tenantId.getValue(), req.employeeId()) == 0)
            throw new IllegalArgumentException("That employee was not found.");
        BigDecimal mine = one("SELECT allocated_days FROM hr_parental_pool_members WHERE tenant_id = ? AND pool_id = ? AND employee_id = ?", tenantId.getValue(), poolId, req.employeeId());
        BigDecimal applied = one("SELECT applied_days FROM hr_parental_pool_members WHERE tenant_id = ? AND pool_id = ? AND employee_id = ?", tenantId.getValue(), poolId, req.employeeId());
        boolean isNew = mine == null;
        if (isNew && count("SELECT count(*) FROM hr_parental_pool_members WHERE tenant_id = ? AND employee_id = ? AND pool_id IN (SELECT id FROM hr_parental_pools WHERE tenant_id = ? AND status = 'ACTIVE')",
                tenantId.getValue(), req.employeeId(), tenantId.getValue()) > 0)
            throw new IllegalArgumentException("This person is already in an open pool. Close that one first.");
        BigDecimal all = allocated(tenantId, poolId);
        BigDecimal others = all.subtract(mine == null ? BigDecimal.ZERO : mine);
        int members = (int) count("SELECT count(*) FROM hr_parental_pool_members WHERE tenant_id = ? AND pool_id = ?", tenantId.getValue(), poolId);
        check(ParentalPoolRules.allocationProblem(p.total, others, req.days(), applied, isNew, members));
        if (isNew) jdbc.update("INSERT INTO hr_parental_pool_members (pool_id, tenant_id, employee_id, allocated_days) VALUES (?, ?, ?, ?)", poolId, tenantId.getValue(), req.employeeId(), req.days());
        else jdbc.update("UPDATE hr_parental_pool_members SET allocated_days = ? WHERE tenant_id = ? AND pool_id = ? AND employee_id = ?", req.days(), tenantId.getValue(), poolId, req.employeeId());
        log(tenantId, poolId, req.employeeId(), "ALLOCATED", "Share set to " + req.days().stripTrailingZeros().toPlainString() + " days", req.reason(), actor);
    }

    /** Posts the share not yet on the balance as one dated PARENTAL adjustment. Returns the days put on. */
    @Transactional
    public BigDecimal putOnBalance(TenantId tenantId, UUID poolId, UUID employeeId, ParentalPoolDtos.ActionRequest req, UUID actor) {
        who(actor);
        Pool p = lock(tenantId, poolId);
        check(ParentalPoolRules.reasonProblem(req.reason()));
        BigDecimal allocated = one("SELECT allocated_days FROM hr_parental_pool_members WHERE tenant_id = ? AND pool_id = ? AND employee_id = ?", tenantId.getValue(), poolId, employeeId);
        if (allocated == null) throw new IllegalArgumentException("That person has no share in this pool.");
        BigDecimal applied = one("SELECT applied_days FROM hr_parental_pool_members WHERE tenant_id = ? AND pool_id = ? AND employee_id = ?", tenantId.getValue(), poolId, employeeId);
        BigDecimal days = ParentalPoolRules.toApply(allocated, applied);
        if (days.signum() == 0) throw new IllegalArgumentException("Nothing is left to put on this person's balance.");
        leaveService.adjust(tenantId, employeeId, new LeaveAdjustmentRequest(LeaveRules.PARENTAL, BusinessTime.sastToday(), days, "Shared parental leave pool: " + p.label), actor);
        jdbc.update("UPDATE hr_parental_pool_members SET applied_days = allocated_days WHERE tenant_id = ? AND pool_id = ? AND employee_id = ?", tenantId.getValue(), poolId, employeeId);
        log(tenantId, poolId, employeeId, "APPLIED", days.stripTrailingZeros().toPlainString() + " days put on the parental leave balance", req.reason(), actor);
        return days;
    }

    @Transactional
    public void close(TenantId tenantId, UUID poolId, ParentalPoolDtos.ActionRequest req, UUID actor) {
        who(actor);
        lock(tenantId, poolId);
        check(ParentalPoolRules.reasonProblem(req.reason()));
        jdbc.update("UPDATE hr_parental_pools SET status = 'CLOSED' WHERE tenant_id = ? AND id = ?", tenantId.getValue(), poolId);
        log(tenantId, poolId, null, "CLOSED", "Pool closed", req.reason(), actor);
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private record Pool(String label, BigDecimal total) {}

    /** The open pool of this company, locked for the change. */
    private Pool lock(TenantId tenantId, UUID poolId) {
        List<Pool> l = jdbc.query("SELECT label, total_days, status FROM hr_parental_pools WHERE tenant_id = ? AND id = ? FOR UPDATE",
                (rs, i) -> rs.getString(3).equals("ACTIVE") ? new Pool(rs.getString(1), rs.getBigDecimal(2)) : null, tenantId.getValue(), poolId);
        if (l.isEmpty()) throw new IllegalArgumentException("That pool was not found.");
        if (l.get(0) == null) throw new IllegalStateException("That pool is closed.");
        return l.get(0);
    }

    private BigDecimal allocated(TenantId tenantId, UUID poolId) {
        BigDecimal v = one("SELECT COALESCE(SUM(allocated_days), 0) FROM hr_parental_pool_members WHERE tenant_id = ? AND pool_id = ?", tenantId.getValue(), poolId);
        return v == null ? BigDecimal.ZERO : v;
    }

    private BigDecimal one(String sql, Object... args) {
        List<BigDecimal> l = jdbc.query(sql, (rs, i) -> rs.getBigDecimal(1), args);
        return l.isEmpty() ? null : l.get(0);
    }

    private long count(String sql, Object... args) { Long n = jdbc.queryForObject(sql, Long.class, args); return n == null ? 0 : n; }

    private void log(TenantId tenantId, UUID poolId, UUID employeeId, String action, String detail, String reason, UUID actor) {
        jdbc.update("INSERT INTO hr_parental_pool_history (tenant_id, pool_id, employee_id, action, detail, reason, changed_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                tenantId.getValue(), poolId, employeeId, action, detail, reason.trim(), actor);
    }

    private static void who(UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
    }

    private static void check(String problem) { if (problem != null) throw new IllegalArgumentException(problem); }
}

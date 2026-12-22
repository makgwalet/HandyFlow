package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.RecurringEarningRules;
import za.co.handyflow.platform.hr.dto.RecurringEarningDtos;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * Recurring taxable earnings (regular allowances). Nothing is paid until one is entered. An allowance is never deleted: it is paused, resumed or
 * cancelled with a reason, and every step is kept.
 */
@Service
@RequiredArgsConstructor
public class RecurringEarningService {

    private final JdbcTemplate jdbc;

    private static final String SELECT = """
            SELECT r.*, e.first_name, e.last_name FROM hr_recurring_earnings r
              JOIN hr_employees e ON e.id = r.employee_id AND e.tenant_id = r.tenant_id WHERE r.tenant_id = ? """;

    private static RecurringEarningDtos.View view(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new RecurringEarningDtos.View(rs.getObject("id", UUID.class), rs.getObject("employee_id", UUID.class), rs.getString("first_name") + " " + rs.getString("last_name"),
                rs.getString("description"), rs.getBigDecimal("amount"), rs.getDate("start_date").toLocalDate(), rs.getDate("end_date") == null ? null : rs.getDate("end_date").toLocalDate(),
                rs.getString("basis"), rs.getString("status"), rs.getTimestamp("created_at").toInstant(),
                rs.getTimestamp("ended_at") == null ? null : rs.getTimestamp("ended_at").toInstant(), rs.getString("end_reason"));
    }

    @Transactional(readOnly = true)
    public List<RecurringEarningDtos.View> list(TenantId tenantId, UUID employeeId, String status) {
        StringBuilder sql = new StringBuilder(SELECT);
        List<Object> args = new ArrayList<>(List.of(tenantId.getValue()));
        if (employeeId != null) { sql.append(" AND r.employee_id = ?"); args.add(employeeId); }
        if (status != null && !status.isBlank()) { sql.append(" AND r.status = ?"); args.add(status); }
        sql.append(" ORDER BY r.created_at DESC LIMIT 500");
        return jdbc.query(sql.toString(), (rs, i) -> view(rs), args.toArray());
    }

    private RecurringEarningDtos.View one(TenantId tenantId, UUID id) {
        List<RecurringEarningDtos.View> l = jdbc.query(SELECT + " AND r.id = ?", (rs, i) -> view(rs), tenantId.getValue(), id);
        if (l.isEmpty()) throw new ResourceNotFoundException("Allowance", String.valueOf(id));
        return l.get(0);
    }

    @Transactional(readOnly = true)
    public RecurringEarningDtos.Detail detail(TenantId tenantId, UUID id) {
        RecurringEarningDtos.View v = one(tenantId, id);
        return new RecurringEarningDtos.Detail(v, jdbc.query("SELECT event, detail, reason, at FROM hr_recurring_earning_events WHERE tenant_id = ? AND earning_id = ? ORDER BY at",
                (rs, i) -> new RecurringEarningDtos.Event(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()), tenantId.getValue(), id));
    }

    private void event(TenantId tenantId, UUID id, String event, String detail, String reason, UUID actor) {
        jdbc.update("INSERT INTO hr_recurring_earning_events (tenant_id, earning_id, event, detail, reason, actor) VALUES (?, ?, ?, ?, ?, ?)",
                tenantId.getValue(), id, event, detail, reason == null ? null : reason.trim(), actor);
    }

    @Transactional
    public RecurringEarningDtos.View add(TenantId tenantId, UUID employeeId, RecurringEarningDtos.AddRequest req, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        List<Object[]> emp = jdbc.query("SELECT user_id, start_date FROM hr_employees WHERE tenant_id = ? AND id = ?",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getDate(2) == null ? null : rs.getDate(2).toLocalDate()}, tenantId.getValue(), employeeId);
        if (emp.isEmpty()) throw new IllegalArgumentException("That employee was not found.");
        String problem = RecurringEarningRules.addProblem(req.description(), req.amount(), req.startDate(), req.endDate(), req.basis(), BusinessTime.sastToday(),
                (LocalDate) emp.get(0)[1], actor.equals(emp.get(0)[0]));
        if (problem != null) {
            if (problem.startsWith("You cannot")) throw new AccessDeniedException(problem);
            throw new IllegalArgumentException(problem);
        }
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO hr_recurring_earnings (id, tenant_id, employee_id, description, amount, start_date, end_date, basis, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), employeeId, req.description().trim(), req.amount(), req.startDate(), req.endDate(), req.basis().trim(), actor);
        event(tenantId, id, "ENTERED", req.amount() + " a month from " + req.startDate() + (req.endDate() == null ? "" : " to " + req.endDate()), null, actor);
        return one(tenantId, id);
    }

    @Transactional
    public RecurringEarningDtos.View setStatus(TenantId tenantId, UUID id, String to, String reason, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        RecurringEarningDtos.View v = one(tenantId, id);
        String problem = RecurringEarningRules.statusChangeProblem(v.status(), to, reason);
        if (problem != null) throw new IllegalArgumentException(problem);
        if (RecurringEarningRules.CANCELLED.equals(to))
            jdbc.update("UPDATE hr_recurring_earnings SET status = ?, ended_at = NOW(), end_reason = ? WHERE tenant_id = ? AND id = ?", to, reason.trim(), tenantId.getValue(), id);
        else
            jdbc.update("UPDATE hr_recurring_earnings SET status = ? WHERE tenant_id = ? AND id = ?", to, tenantId.getValue(), id);
        event(tenantId, id, switch (to) { case RecurringEarningRules.PAUSED -> "PAUSED"; case RecurringEarningRules.CANCELLED -> "CANCELLED"; default -> "RESUMED"; }, null, reason, actor);
        return one(tenantId, id);
    }

    @Transactional
    public RecurringEarningDtos.View changeAmount(TenantId tenantId, UUID id, RecurringEarningDtos.AmountRequest req, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        RecurringEarningDtos.View v = one(tenantId, id);
        if (RecurringEarningRules.CANCELLED.equals(v.status())) throw new IllegalArgumentException("This allowance has been cancelled and cannot be changed.");
        String problem = RecurringEarningRules.amountProblem(req.amount(), req.reason());
        if (problem != null) throw new IllegalArgumentException(problem);
        jdbc.update("UPDATE hr_recurring_earnings SET amount = ? WHERE tenant_id = ? AND id = ?", req.amount(), tenantId.getValue(), id);
        event(tenantId, id, "CHANGED", "Amount " + v.amount() + " to " + req.amount(), req.reason(), actor);
        return one(tenantId, id);
    }

    /** What each employee is paid in recurring taxable earnings for a pay whose period is {@code periodStart} to {@code periodEnd}, by description. */
    @Transactional(readOnly = true)
    public Map<UUID, BigDecimal> monthlyFor(TenantId tenantId, LocalDate periodStart, LocalDate periodEnd) {
        Map<UUID, BigDecimal> out = new HashMap<>();
        jdbc.query("SELECT employee_id, amount, status, start_date, end_date FROM hr_recurring_earnings WHERE tenant_id = ? AND status = 'ACTIVE' AND start_date <= ?", rs -> {
            LocalDate end = rs.getDate("end_date") == null ? null : rs.getDate("end_date").toLocalDate();
            if (RecurringEarningRules.appliesTo(rs.getString("status"), rs.getDate("start_date").toLocalDate(), end, periodStart, periodEnd))
                out.merge(rs.getObject("employee_id", UUID.class), rs.getBigDecimal("amount"), BigDecimal::add);
        }, tenantId.getValue(), periodEnd);
        return out;
    }
}

package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.LeavePayRules;
import za.co.handyflow.platform.hr.dto.LeavePayRuleDtos;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The company's pay rule for each kind of parental, study and similar leave. Only the rules a company has chosen are stored; everything else is
 * paid in full as before. A change is recorded with who made it and why, and applies to pay runs calculated afterwards.
 */
@Service
@RequiredArgsConstructor
public class LeavePayRuleService {

    private final JdbcTemplate jdbc;

    /** The rules this company has chosen, by leave type. */
    @Transactional(readOnly = true)
    public Map<String, LeavePayRules.Rule> chosen(TenantId tenantId) {
        Map<String, LeavePayRules.Rule> out = new LinkedHashMap<>();
        jdbc.query("SELECT leave_type, pay_mode, pay_percent FROM hr_leave_pay_rules WHERE tenant_id = ?",
                rs -> { out.put(rs.getString("leave_type"), new LeavePayRules.Rule(rs.getString("pay_mode"), rs.getBigDecimal("pay_percent"))); },
                tenantId.getValue());
        return out;
    }

    @Transactional(readOnly = true)
    public List<LeavePayRuleDtos.Row> view(TenantId tenantId) {
        Map<String, LeavePayRules.Rule> chosen = chosen(tenantId);
        Map<String, java.time.Instant> setAt = new LinkedHashMap<>();
        jdbc.query("SELECT leave_type, set_at FROM hr_leave_pay_rules WHERE tenant_id = ?",
                rs -> { setAt.put(rs.getString("leave_type"), rs.getTimestamp("set_at").toInstant()); }, tenantId.getValue());
        List<LeavePayRuleDtos.Row> rows = new ArrayList<>();
        for (String type : LeavePayRules.RULE_TYPES) {
            LeavePayRules.Rule r = chosen.getOrDefault(type, LeavePayRules.DEFAULT);
            rows.add(new LeavePayRuleDtos.Row(type, r.mode(), r.percent(), LeavePayRules.describe(r), chosen.containsKey(type), setAt.get(type)));
        }
        return rows;
    }

    @Transactional
    public List<LeavePayRuleDtos.Row> set(TenantId tenantId, String leaveType, String mode, BigDecimal percent, String reason, UUID actor) {
        String type = leaveType == null ? null : leaveType.trim().toUpperCase();
        String problem = LeavePayRules.problem(type, mode, percent);
        if (problem != null) throw new IllegalArgumentException(problem);
        if (reason == null || reason.trim().length() < 5) throw new IllegalArgumentException("Give a reason for the change, so it can be explained later.");
        if (actor == null) throw new org.springframework.security.access.AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");

        LeavePayRules.Rule before = chosen(tenantId).get(type);
        BigDecimal pct = LeavePayRules.PERCENT.equals(mode) ? percent.setScale(2, java.math.RoundingMode.HALF_UP) : null;
        jdbc.update("""
                INSERT INTO hr_leave_pay_rules (tenant_id, leave_type, pay_mode, pay_percent, set_by, set_at) VALUES (?, ?, ?, ?, ?, NOW())
                ON CONFLICT (tenant_id, leave_type) DO UPDATE SET pay_mode = EXCLUDED.pay_mode, pay_percent = EXCLUDED.pay_percent,
                    set_by = EXCLUDED.set_by, set_at = NOW()""", tenantId.getValue(), type, mode, pct, actor);
        jdbc.update("""
                INSERT INTO hr_leave_pay_rule_history (tenant_id, leave_type, old_mode, old_percent, new_mode, new_percent, reason, changed_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", tenantId.getValue(), type, before == null ? null : before.mode(),
                before == null ? null : before.percent(), mode, pct, reason.trim(), actor);
        return view(tenantId);
    }
}

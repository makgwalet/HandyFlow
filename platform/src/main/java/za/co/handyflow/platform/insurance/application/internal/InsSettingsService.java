package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurance.domain.model.InsAccessRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Insurance settings (the settlement check) and who is limited to which types of cover. Tenant-scoped. */
@Service
@RequiredArgsConstructor
public class InsSettingsService {

    public record Settings(boolean separateSettlement, BigDecimal settlementApprovalOver, boolean approveCancel, boolean approveLowerSum) {}
    public record SettingsRequest(boolean separateSettlement, BigDecimal settlementApprovalOver, boolean approveCancel, boolean approveLowerSum) {}
    public record UserRow(UUID id, String name, String email, List<String> lines, List<UUID> entityIds) {}

    private final JdbcTemplate jdbc;
    private final InsEntityService entityService;

    @Transactional(readOnly = true)
    public Settings get(TenantId t) {
        return jdbc.query("SELECT separate_settlement, settlement_approval_over, approve_cancel, approve_lower_sum FROM ins_settings WHERE tenant_id = ?",
                rs -> rs.next() ? new Settings(rs.getBoolean(1), rs.getBigDecimal(2), rs.getBoolean(3), rs.getBoolean(4)) : new Settings(false, null, false, false), t.getValue());
    }

    @Transactional
    public Settings save(TenantId t, SettingsRequest r) {
        if (r.settlementApprovalOver() != null && r.settlementApprovalOver().signum() < 0) throw new HandyFlowException("The amount cannot be negative", HttpStatus.BAD_REQUEST, "INSURANCE_SETTINGS_INVALID");
        BigDecimal over = r.separateSettlement() ? r.settlementApprovalOver() : null;
        jdbc.update("""
                INSERT INTO ins_settings (tenant_id, separate_settlement, settlement_approval_over, approve_cancel, approve_lower_sum, updated_at) VALUES (?,?,?,?,?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET separate_settlement = EXCLUDED.separate_settlement, settlement_approval_over = EXCLUDED.settlement_approval_over,
                    approve_cancel = EXCLUDED.approve_cancel, approve_lower_sum = EXCLUDED.approve_lower_sum, updated_at = now()
                """, t.getValue(), r.separateSettlement(), over, r.approveCancel(), r.approveLowerSum());
        return get(t);
    }

    /** Active staff and the types of cover each is limited to (empty = no limit). */
    @Transactional(readOnly = true)
    public List<UserRow> users(TenantId t) {
        java.util.Map<UUID, List<UUID>> ents = entityService.scopes(t);
        return jdbc.query("""
                SELECT u.id, trim(coalesce(u.first_name,'') || ' ' || coalesce(u.last_name,'')) AS name, u.email,
                       (SELECT string_agg(s.line_of_business, ',' ORDER BY s.line_of_business) FROM ins_user_scope s WHERE s.tenant_id = u.tenant_id AND s.user_id = u.id) AS lines
                FROM users u WHERE u.tenant_id = ? AND u.status = 'ACTIVE' ORDER BY 2, u.email
                """, (rs, n) -> new UserRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4) == null ? List.of() : List.of(rs.getString(4).split(",")), ents.getOrDefault(rs.getObject(1, UUID.class), List.of())), t.getValue());
    }

    @Transactional
    public List<String> setScope(TenantId t, UUID userId, List<String> lines) {
        String problem = InsAccessRules.scopeProblem(lines);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INSURANCE_SCOPE_INVALID");
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM users WHERE tenant_id = ? AND id = ?", Integer.class, t.getValue(), userId);
        if (exists == null || exists == 0) throw new za.co.handyflow.platform.shared.ResourceNotFoundException("User", userId.toString());
        jdbc.update("DELETE FROM ins_user_scope WHERE tenant_id = ? AND user_id = ?", t.getValue(), userId);
        for (String l : InsAccessRules.distinct(lines)) jdbc.update("INSERT INTO ins_user_scope (tenant_id, user_id, line_of_business) VALUES (?,?,?)", t.getValue(), userId, l);
        return lines == null ? List.of() : List.copyOf(InsAccessRules.distinct(lines));
    }
}

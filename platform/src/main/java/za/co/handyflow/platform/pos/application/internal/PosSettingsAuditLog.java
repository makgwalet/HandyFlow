package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.pos.dto.PosSetupDtos.SettingChange;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

/** POS-2 (audit B15): who changed which setting, from what, to what. Written in the same transaction as the change. */
@Component
@RequiredArgsConstructor
public class PosSettingsAuditLog {

    private final JdbcTemplate jdbc;

    @Transactional
    public void record(TenantId tenantId, List<PosSetupRules.Change> changes, String source) {
        if (changes.isEmpty()) return;
        UUID user = TenantContext.getCurrentUserId();
        String name = TenantContext.getCurrentUserName();
        for (PosSetupRules.Change c : changes) {
            jdbc.update("INSERT INTO pos_settings_audit (id, tenant_id, changed_by, changed_by_name, setting, old_value, new_value, source) "
                            + "VALUES (?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), tenantId.getValue(), user, cut(name, 200), c.setting(), cut(c.oldValue(), 200), cut(c.newValue(), 200), source);
        }
    }

    @Transactional(readOnly = true)
    public List<SettingChange> history(TenantId tenantId, int limit) {
        int n = Math.max(1, Math.min(limit, 500));
        return jdbc.query("SELECT changed_at, changed_by_name, setting, old_value, new_value, source FROM pos_settings_audit "
                        + "WHERE tenant_id = ? ORDER BY changed_at DESC, setting LIMIT ?",
                (rs, i) -> {
                    Timestamp t = rs.getTimestamp("changed_at");
                    return new SettingChange(t == null ? null : t.toInstant(), rs.getString("changed_by_name"), rs.getString("setting"),
                            rs.getString("old_value"), rs.getString("new_value"), rs.getString("source"));
                }, tenantId.getValue(), n);
    }

    private static String cut(String s, int max) { return s == null ? null : (s.length() > max ? s.substring(0, max) : s); }
}

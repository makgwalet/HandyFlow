package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.invoicing.domain.model.ReminderRules;
import za.co.handyflow.platform.invoicing.domain.model.ReminderRules.Settings;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** A company's overdue-reminder settings and the customers it does not chase. */
@Service
@RequiredArgsConstructor
public class ReminderSettingsService {

    private final JdbcTemplate jdbc;

    public record View(boolean enabled, List<Integer> ladder, int sendHour, boolean weekdaysOnly, boolean configured) {}

    @Transactional(readOnly = true)
    public Settings get(TenantId tenantId) {
        List<Settings> rows = jdbc.query("SELECT enabled, ladder, send_hour, weekdays_only FROM inv_reminder_settings WHERE tenant_id = ?",
                (rs, i) -> {
                    List<Integer> ladder = ReminderRules.parseLadder(rs.getString("ladder"));
                    return new Settings(rs.getBoolean("enabled"), ReminderRules.ladderProblem(ladder) == null ? ladder : ReminderRules.DEFAULT_LADDER,
                            rs.getInt("send_hour"), rs.getBoolean("weekdays_only"));
                }, tenantId.getValue());
        return rows.isEmpty() ? Settings.DEFAULT : rows.get(0);
    }

    @Transactional(readOnly = true)
    public View view(TenantId tenantId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM inv_reminder_settings WHERE tenant_id = ?", Integer.class, tenantId.getValue());
        Settings s = get(tenantId);
        return new View(s.enabled(), s.ladder(), s.sendHour(), s.weekdaysOnly(), n != null && n > 0);
    }

    @Transactional
    public View save(TenantId tenantId, boolean enabled, List<Integer> ladder, int sendHour, boolean weekdaysOnly, UUID userId) {
        String problem = ReminderRules.settingsProblem(ladder, sendHour);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_REMINDER_SETTINGS");
        jdbc.update("""
                INSERT INTO inv_reminder_settings (tenant_id, enabled, ladder, send_hour, weekdays_only, updated_by) VALUES (?,?,?,?,?,?)
                ON CONFLICT (tenant_id) DO UPDATE SET enabled = EXCLUDED.enabled, ladder = EXCLUDED.ladder, send_hour = EXCLUDED.send_hour,
                    weekdays_only = EXCLUDED.weekdays_only, updated_at = NOW(), updated_by = EXCLUDED.updated_by
                """, tenantId.getValue(), enabled, ReminderRules.formatLadder(ladder), sendHour, weekdaysOnly, userId);
        return view(tenantId);
    }

    @Transactional(readOnly = true)
    public boolean optedOut(TenantId tenantId, UUID customerId) {
        if (customerId == null) return false;
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM inv_reminder_opt_out WHERE tenant_id = ? AND customer_id = ?", Integer.class, tenantId.getValue(), customerId);
        return n != null && n > 0;
    }

    @Transactional
    public void setOptedOut(TenantId tenantId, UUID customerId, boolean optedOut, UUID userId) {
        if (optedOut) {
            jdbc.update("INSERT INTO inv_reminder_opt_out (tenant_id, customer_id, created_by) VALUES (?,?,?) ON CONFLICT DO NOTHING", tenantId.getValue(), customerId, userId);
        } else {
            jdbc.update("DELETE FROM inv_reminder_opt_out WHERE tenant_id = ? AND customer_id = ?", tenantId.getValue(), customerId);
        }
    }
}

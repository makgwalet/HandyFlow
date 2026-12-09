package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Per-business Bookkeeping switches. Everything is OFF until an administrator turns it on. */
@Service
@RequiredArgsConstructor
public class BkSettingsService {

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    public record Settings(String journalSeparation, int closeDueDay, String clientReminders, int reminderAfterDays, String reconciliationReview) {}

    @Transactional(readOnly = true)
    public Settings get(TenantId tenantId) {
        List<Settings> r = jdbc.query("SELECT journal_separation, close_due_day, client_reminders, reminder_after_days, reconciliation_review FROM bk_settings WHERE tenant_id = ?",
                (rs, n) -> new Settings(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getInt(4), rs.getString(5)), tenantId.getValue());
        return r.isEmpty() ? new Settings("OFF", BkDeadlineRules.DEFAULT_DUE_DAY, "OFF", BkReminderRules.DEFAULT_AFTER_DAYS, "OFF") : r.get(0);
    }

    @Transactional(readOnly = true)
    public boolean journalSeparationOn(TenantId tenantId) {
        return "ON".equals(get(tenantId).journalSeparation());
    }

    @Transactional(readOnly = true)
    public boolean reconciliationReviewOn(TenantId tenantId) {
        return "ON".equals(get(tenantId).reconciliationReview());
    }

    @Transactional
    public Settings setJournalSeparation(TenantId tenantId, String mode, UUID by) {
        if (!"ON".equals(mode) && !"OFF".equals(mode)) {
            throw new HandyFlowException("Journal separation must be ON or OFF", HttpStatus.BAD_REQUEST, "INVALID_SETTING");
        }
        String was = get(tenantId).journalSeparation();
        jdbc.update("""
                INSERT INTO bk_settings (tenant_id, journal_separation, updated_by, updated_at) VALUES (?, ?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET journal_separation = EXCLUDED.journal_separation,
                    updated_by = EXCLUDED.updated_by, updated_at = now()""", tenantId.getValue(), mode, by);
        trail.record(tenantId, "BK_JOURNAL_SEPARATION_CHANGED", "BK_SETTINGS", tenantId.getValue(), Map.of("journalSeparation", was),
                Map.of("journalSeparation", mode));
        return get(tenantId);
    }

    @Transactional
    public Settings setCloseDueDay(TenantId tenantId, int day, UUID by) {
        String problem = BkDeadlineRules.dueDayProblem(day);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_SETTING");
        int was = get(tenantId).closeDueDay();
        jdbc.update("""
                INSERT INTO bk_settings (tenant_id, close_due_day, updated_by, updated_at) VALUES (?, ?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET close_due_day = EXCLUDED.close_due_day, updated_by = EXCLUDED.updated_by, updated_at = now()""",
                tenantId.getValue(), day, by);
        trail.record(tenantId, "BK_CLOSE_DUE_DAY_CHANGED", "BK_SETTINGS", tenantId.getValue(), Map.of("closeDueDay", was), Map.of("closeDueDay", day));
        return get(tenantId);
    }

    @Transactional
    public Settings setClientReminders(TenantId tenantId, String mode, Integer afterDays, UUID by) {
        if (mode != null && !"ON".equals(mode) && !"OFF".equals(mode)) {
            throw new HandyFlowException("Client reminders must be ON or OFF", HttpStatus.BAD_REQUEST, "INVALID_SETTING");
        }
        if (afterDays != null) {
            String problem = BkReminderRules.daysProblem(afterDays);
            if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_SETTING");
        }
        Settings was = get(tenantId);
        String newMode = mode != null ? mode : was.clientReminders();
        int newDays = afterDays != null ? afterDays : was.reminderAfterDays();
        jdbc.update("""
                INSERT INTO bk_settings (tenant_id, client_reminders, reminder_after_days, updated_by, updated_at) VALUES (?, ?, ?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET client_reminders = EXCLUDED.client_reminders, reminder_after_days = EXCLUDED.reminder_after_days,
                    updated_by = EXCLUDED.updated_by, updated_at = now()""", tenantId.getValue(), newMode, newDays, by);
        trail.record(tenantId, "BK_CLIENT_REMINDERS_CHANGED", "BK_SETTINGS", tenantId.getValue(),
                Map.of("clientReminders", was.clientReminders(), "reminderAfterDays", was.reminderAfterDays()),
                Map.of("clientReminders", newMode, "reminderAfterDays", newDays));
        return get(tenantId);
    }

    @Transactional
    public Settings setReconciliationReview(TenantId tenantId, String mode, UUID by) {
        if (!"ON".equals(mode) && !"OFF".equals(mode)) {
            throw new HandyFlowException("Reconciliation review must be ON or OFF", HttpStatus.BAD_REQUEST, "INVALID_SETTING");
        }
        String was = get(tenantId).reconciliationReview();
        jdbc.update("""
                INSERT INTO bk_settings (tenant_id, reconciliation_review, updated_by, updated_at) VALUES (?, ?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET reconciliation_review = EXCLUDED.reconciliation_review,
                    updated_by = EXCLUDED.updated_by, updated_at = now()""", tenantId.getValue(), mode, by);
        trail.record(tenantId, "BK_RECONCILIATION_REVIEW_CHANGED", "BK_SETTINGS", tenantId.getValue(), Map.of("reconciliationReview", was),
                Map.of("reconciliationReview", mode));
        return get(tenantId);
    }
}

package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Representatives and training: a record of who acts for the brokerage, the reference staff typed for them, and the training they log.
 * A record only. Nothing is checked against any regulator, no standard is named, there are no targets or pass marks, and no reminders are sent;
 * a list simply shows whose end date has passed or falls within the company's window. An ended representative is final. A training entry is
 * never edited: a wrong one is voided with a reason and left out of the hours. The history keeps the status only, never a name, reference or reason.
 */
@Service
@RequiredArgsConstructor
public class InsBrokGovernanceService {

    private final JdbcTemplate jdbc;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, String status) {
        LocalDate today = LocalDate.now();
        int window = expiryWindowDays(tenantId);
        List<Object> args = new ArrayList<>();
        args.add(today.getYear());
        args.add(tenantId.getValue());
        String sql = "SELECT r.id, r.person_name AS \"personName\", r.user_id AS \"userId\", r.role_title AS \"roleTitle\", r.reference, r.start_date AS \"startDate\", "
                + "r.end_date AS \"endDate\", r.status, COALESCE((SELECT SUM(t.hours) FROM insbrok_training t WHERE t.tenant_id = r.tenant_id AND t.representative_id = r.id "
                + "AND t.status = 'RECORDED' AND EXTRACT(YEAR FROM t.completed_on) = ?), 0) AS \"hoursThisYear\" "
                + "FROM insbrok_representatives r WHERE r.tenant_id = ? ";
        if (status != null && !status.isBlank()) { sql += "AND r.status = ? "; args.add(status); }
        List<Map<String, Object>> rows = jdbc.queryForList(sql + "ORDER BY r.person_name LIMIT 500", args.toArray());
        for (Map<String, Object> r : rows) {
            Date end = (Date) r.get("endDate");
            r.put("expiryState", InsBrokRules.repExpiryState(String.valueOf(r.get("status")), end == null ? null : end.toLocalDate(), today, window));
        }
        return rows;
    }

    @Transactional
    public UUID create(TenantId tenantId, String name, UUID userId, String roleTitle, String reference, LocalDate start, LocalDate end, UUID createdBy) {
        InsBrokRules.requireRepresentative(name, roleTitle, reference, start, end);
        requireCompanyUser(tenantId, userId);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_representatives (id, tenant_id, person_name, user_id, role_title, reference, start_date, end_date, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), name.trim(), userId, roleTitle.trim(), blankToNull(reference), Date.valueOf(start), end == null ? null : Date.valueOf(end), createdBy);
        history.record(tenantId, "REPRESENTATIVE", id, "REP_ADDED", "Representative added");
        return id;
    }

    /** Edits a representative who has not ended. The status changes only through move. */
    @Transactional
    public void update(TenantId tenantId, UUID id, String name, UUID userId, String roleTitle, String reference, LocalDate start, LocalDate end) {
        Map<String, Object> r = require(tenantId, id);
        if ("ENDED".equals(String.valueOf(r.get("status")))) throw new IllegalStateException("An ended representative cannot be edited");
        InsBrokRules.requireRepresentative(name, roleTitle, reference, start, end);
        requireCompanyUser(tenantId, userId);
        jdbc.update("UPDATE insbrok_representatives SET person_name = ?, user_id = ?, role_title = ?, reference = ?, start_date = ?, end_date = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status <> 'ENDED'",
                name.trim(), userId, roleTitle.trim(), blankToNull(reference), Date.valueOf(start), end == null ? null : Date.valueOf(end), tenantId.getValue(), id);
        history.record(tenantId, "REPRESENTATIVE", id, "REP_EDITED", "Representative edited");
    }

    @Transactional
    public void move(TenantId tenantId, UUID id, String status, LocalDate endDate) {
        Map<String, Object> r = require(tenantId, id);
        String from = String.valueOf(r.get("status"));
        InsBrokRules.requireRepMove(from, status, ((Date) r.get("start_date")).toLocalDate(), endDate, LocalDate.now());
        jdbc.update("UPDATE insbrok_representatives SET status = ?, end_date = CASE WHEN ? = 'ENDED' THEN ? ELSE end_date END, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = ?",
                status, status, "ENDED".equals(status) ? Date.valueOf(endDate) : null, tenantId.getValue(), id, from);
        history.record(tenantId, "REPRESENTATIVE", id, "REP_" + status, "Representative " + status.toLowerCase());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> training(TenantId tenantId, UUID representativeId) {
        require(tenantId, representativeId);
        return jdbc.queryForList("SELECT id, activity, provider, completed_on AS \"completedOn\", hours, status, void_reason AS \"voidReason\" FROM insbrok_training "
                + "WHERE tenant_id = ? AND representative_id = ? ORDER BY completed_on DESC, created_at DESC LIMIT 500", tenantId.getValue(), representativeId);
    }

    @Transactional
    public UUID addTraining(TenantId tenantId, UUID representativeId, String activity, String provider, LocalDate completedOn, BigDecimal hours, UUID userId) {
        Map<String, Object> r = require(tenantId, representativeId);
        if ("ENDED".equals(String.valueOf(r.get("status")))) throw new IllegalStateException("An ended representative's record is final");
        InsBrokRules.requireTraining(activity, provider, completedOn, hours, LocalDate.now());
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_training (id, tenant_id, representative_id, activity, provider, completed_on, hours, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), representativeId, activity.trim(), blankToNull(provider), Date.valueOf(completedOn), hours, userId);
        history.record(tenantId, "REPRESENTATIVE", representativeId, "TRAINING_ADDED", "Training entry added");
        return id;
    }

    /** Voids a training entry with a reason. The entry stays and is left out of the hours. Voiding is final. */
    @Transactional
    public void voidTraining(TenantId tenantId, UUID trainingId, String reason) {
        InsBrokRules.requireVoidReason(reason);
        List<UUID> reps = jdbc.queryForList("SELECT representative_id FROM insbrok_training WHERE tenant_id = ? AND id = ?", UUID.class, tenantId.getValue(), trainingId);
        if (reps.isEmpty()) throw new ResourceNotFoundException("InsBrokTraining", trainingId.toString());
        int n = jdbc.update("UPDATE insbrok_training SET status = 'VOID', void_reason = ? WHERE tenant_id = ? AND id = ? AND status = 'RECORDED'", reason.trim(), tenantId.getValue(), trainingId);
        if (n == 0) throw new IllegalStateException("That entry is already voided");
        history.record(tenantId, "REPRESENTATIVE", reps.get(0), "TRAINING_VOIDED", "Training entry voided");
    }

    @Transactional(readOnly = true)
    public int expiryWindowDays(TenantId tenantId) {
        List<Integer> rows = jdbc.queryForList("SELECT expiry_window_days FROM insbrok_governance_settings WHERE tenant_id = ?", Integer.class, tenantId.getValue());
        return rows.isEmpty() ? InsBrokRules.EXPIRY_WINDOW_DEFAULT : rows.get(0);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> settings(TenantId tenantId) {
        List<BigDecimal> note = jdbc.queryForList("SELECT yearly_hours_note FROM insbrok_governance_settings WHERE tenant_id = ?", BigDecimal.class, tenantId.getValue());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("expiryWindowDays", expiryWindowDays(tenantId));
        out.put("yearlyHoursNote", note.isEmpty() ? null : note.get(0));
        return out;
    }

    @Transactional
    public void saveSettings(TenantId tenantId, int days, BigDecimal yearlyHoursNote, UUID userId) {
        InsBrokAccessService.requireAdmin("Only an admin can change these settings");
        InsBrokRules.requireExpiryWindow(days);
        InsBrokRules.requireYearlyHoursNote(yearlyHoursNote);
        jdbc.update("INSERT INTO insbrok_governance_settings (tenant_id, expiry_window_days, yearly_hours_note, updated_by, updated_at) VALUES (?, ?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET expiry_window_days = EXCLUDED.expiry_window_days, yearly_hours_note = EXCLUDED.yearly_hours_note, "
                + "updated_by = EXCLUDED.updated_by, updated_at = now()", tenantId.getValue(), days, yearlyHoursNote, userId);
        history.record(tenantId, "SETTINGS", tenantId.getValue(), "GOVERNANCE_SETTINGS", "Representative settings changed");
    }

    private void requireCompanyUser(TenantId tenantId, UUID userId) {
        if (userId == null) return;
        Integer n = jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ?", Integer.class, userId, tenantId.getValue());
        if (n == null || n == 0) throw new IllegalArgumentException("Choose a person from your company");
    }

    private Map<String, Object> require(TenantId tenantId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT status, start_date FROM insbrok_representatives WHERE tenant_id = ? AND id = ?", tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokRepresentative", id.toString());
        return rows.get(0);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

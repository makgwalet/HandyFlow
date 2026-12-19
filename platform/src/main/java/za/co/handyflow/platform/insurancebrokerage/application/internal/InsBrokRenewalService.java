package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The renewals work list: active policies expiring within the company's look-ahead, and policies that expired in the last few weeks without
 * anyone recording what happened. An outcome is recorded once per policy per expiry date and only ever added. Recording one changes no
 * policy, raises no invoice and posts nothing; renewing is still done on the policy. Adviser access applies, so an adviser sees their own
 * clients' renewals. The history keeps the outcome, never the note.
 */
@Service
@RequiredArgsConstructor
public class InsBrokRenewalService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    @Transactional(readOnly = true)
    public int lookaheadDays(TenantId tenantId) {
        List<Integer> rows = jdbc.queryForList("SELECT renewal_lookahead_days FROM insbrok_settings WHERE tenant_id = ?", Integer.class, tenantId.getValue());
        return rows.isEmpty() ? InsBrokRules.RENEWAL_LOOKAHEAD_DEFAULT : rows.get(0);
    }

    /** Admin only at the controller. Saves how many days before expiry a policy appears on the list. */
    @Transactional
    public void setLookaheadDays(TenantId tenantId, Integer days, UUID userId) {
        InsBrokRules.requireLookahead(days);
        int before = lookaheadDays(tenantId);
        jdbc.update("INSERT INTO insbrok_settings (tenant_id, renewal_lookahead_days, updated_by, updated_at) VALUES (?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET renewal_lookahead_days = EXCLUDED.renewal_lookahead_days, updated_by = EXCLUDED.updated_by, updated_at = now()",
                tenantId.getValue(), days, userId);
        history.record(tenantId, "SETTINGS", tenantId.getValue(), "UPDATED", "Renewal look-ahead: " + before + " to " + days + " days");
    }

    /** The list, soonest expiry first. With openOnly, policies whose outcome is already recorded are left out. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, boolean openOnly) {
        LocalDate today = LocalDate.now();
        UUID adviser = access.restrictedTo(tenantId);
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        args.add(Date.valueOf(today.plusDays(lookaheadDays(tenantId))));
        args.add(Date.valueOf(today.minusDays(InsBrokRules.RENEWAL_GRACE_DAYS)));
        String sql = "SELECT p.id AS \"policyId\", p.policy_number AS \"policyNumber\", p.line_of_business AS \"lineOfBusiness\", p.status, p.expiry_date AS \"expiryDate\", "
                + "c.id AS \"clientId\", c.client_name AS \"clientName\", i.name AS \"insurerName\", o.outcome, o.note AS \"outcomeNote\", o.recorded_at AS \"outcomeAt\" "
                + "FROM insbrok_policies p JOIN insbrok_clients c ON c.id = p.client_id AND c.tenant_id = p.tenant_id "
                + "JOIN insbrok_insurers i ON i.id = p.insurer_id AND i.tenant_id = p.tenant_id "
                + "LEFT JOIN insbrok_renewal_outcomes o ON o.policy_id = p.id AND o.expiry_date = p.expiry_date "
                + "WHERE p.tenant_id = ? AND p.status IN ('ACTIVE','EXPIRED') AND p.expiry_date IS NOT NULL AND p.expiry_date <= ? AND p.expiry_date >= ? "
                + (openOnly ? "AND o.id IS NULL " : "")
                + (adviser == null ? "" : "AND c.adviser_user_id = ? ")
                + "ORDER BY p.expiry_date, p.policy_number LIMIT 500";
        if (adviser != null) args.add(adviser);
        List<Map<String, Object>> rows = jdbc.queryForList(sql, args.toArray());
        for (Map<String, Object> r : rows) {
            LocalDate expiry = ((Date) r.get("expiryDate")).toLocalDate();
            long left = ChronoUnit.DAYS.between(today, expiry);
            r.put("daysLeft", left);
            r.put("state", InsBrokRules.renewalState(left, r.get("outcome") != null));
        }
        return rows;
    }

    /** Records what happened at renewal for the policy's current expiry date. Once only; the note is never edited. */
    @Transactional
    public UUID recordOutcome(TenantId tenantId, UUID policyId, String outcome, String note, UUID userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT client_id, status, expiry_date FROM insbrok_policies WHERE tenant_id = ? AND id = ?", tenantId.getValue(), policyId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokPolicy", policyId.toString());
        access.requireClient(tenantId, (UUID) rows.get(0).get("client_id"));
        String status = String.valueOf(rows.get(0).get("status"));
        Date expiry = (Date) rows.get(0).get("expiry_date");
        if (expiry == null || !("ACTIVE".equals(status) || "EXPIRED".equals(status))) throw new IllegalStateException("Only an active or expired policy can have a renewal outcome");
        InsBrokRules.requireRenewalOutcome(outcome, note);
        Integer already = jdbc.queryForObject("SELECT count(*) FROM insbrok_renewal_outcomes WHERE policy_id = ? AND expiry_date = ?", Integer.class, policyId, expiry);
        if (already != null && already > 0) throw new IllegalStateException("An outcome has already been recorded for this expiry date");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_renewal_outcomes (id, tenant_id, policy_id, expiry_date, outcome, note, recorded_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), policyId, expiry, outcome, note == null || note.isBlank() ? null : note.trim(), userId);
        history.record(tenantId, "POLICY", policyId, "RENEWAL_OUTCOME", "Renewal outcome: " + outcome.toLowerCase());
        return id;
    }
}

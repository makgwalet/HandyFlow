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
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Claims assistance: a log of claims the brokerage helps clients with, from report to the insurer's answer. The brokerage does not decide a
 * claim. Amounts are notes only: nothing is paid, posted or counted towards commission. A claim can be edited only while it is just reported;
 * after that it is only moved on, and a closed claim is final. Adviser access applies through the client. The history keeps the new status,
 * never the description, note, reference or amounts.
 */
@Service
@RequiredArgsConstructor
public class InsBrokClaimService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    private static final String SELECT = "SELECT k.id, k.policy_id AS \"policyId\", p.policy_number AS \"policyNumber\", c.client_name AS \"clientName\", k.incident_date AS \"incidentDate\", "
            + "k.reported_on AS \"reportedOn\", k.description, k.amount_claimed AS \"amountClaimed\", k.amount_settled AS \"amountSettled\", k.status, "
            + "k.insurer_reference AS \"insurerReference\", k.outcome_note AS \"outcomeNote\" FROM insbrok_claims k "
            + "JOIN insbrok_policies p ON p.id = k.policy_id AND p.tenant_id = k.tenant_id JOIN insbrok_clients c ON c.id = k.client_id AND c.tenant_id = k.tenant_id WHERE k.tenant_id = ? ";

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, String status) {
        UUID adviser = access.restrictedTo(tenantId);
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = SELECT;
        if (status != null && !status.isBlank()) { sql += "AND k.status = ? "; args.add(status); }
        if (adviser != null) { sql += "AND c.adviser_user_id = ? "; args.add(adviser); }
        return jdbc.queryForList(sql + "ORDER BY k.reported_on DESC, k.created_at DESC LIMIT 500", args.toArray());
    }

    /** Policies a claim can be logged against: any that is not still a quote, within the person's access. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> policyOptions(TenantId tenantId) {
        UUID adviser = access.restrictedTo(tenantId);
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = "SELECT p.id, p.policy_number AS \"policyNumber\", c.client_name AS \"clientName\" FROM insbrok_policies p "
                + "JOIN insbrok_clients c ON c.id = p.client_id AND c.tenant_id = p.tenant_id WHERE p.tenant_id = ? AND p.status <> 'QUOTE' ";
        if (adviser != null) { sql += "AND c.adviser_user_id = ? "; args.add(adviser); }
        return jdbc.queryForList(sql + "ORDER BY c.client_name, p.policy_number LIMIT 500", args.toArray());
    }

    @Transactional
    public UUID create(TenantId tenantId, UUID policyId, LocalDate incidentDate, String description, BigDecimal amountClaimed, UUID userId) {
        InsBrokRules.requireClaim(incidentDate, description, amountClaimed, LocalDate.now());
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT client_id, status FROM insbrok_policies WHERE tenant_id = ? AND id = ?", tenantId.getValue(), policyId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokPolicy", String.valueOf(policyId));
        UUID clientId = (UUID) rows.get(0).get("client_id");
        access.requireClient(tenantId, clientId);
        if ("QUOTE".equals(String.valueOf(rows.get(0).get("status")))) throw new IllegalStateException("A claim cannot be logged against a quote");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_claims (id, tenant_id, policy_id, client_id, incident_date, description, amount_claimed, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), policyId, clientId, Date.valueOf(incidentDate), description.trim(), amountClaimed, userId);
        history.record(tenantId, "POLICY", policyId, "CLAIM_REPORTED", "Claim reported");
        return id;
    }

    /** Edits a claim that has only been reported. */
    @Transactional
    public void update(TenantId tenantId, UUID id, LocalDate incidentDate, String description, BigDecimal amountClaimed) {
        Map<String, Object> k = require(tenantId, id);
        if (!"REPORTED".equals(String.valueOf(k.get("status")))) throw new IllegalStateException("Only a claim that has not been sent to the insurer can be edited");
        InsBrokRules.requireClaim(incidentDate, description, amountClaimed, LocalDate.now());
        jdbc.update("UPDATE insbrok_claims SET incident_date = ?, description = ?, amount_claimed = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'REPORTED'",
                Date.valueOf(incidentDate), description.trim(), amountClaimed, tenantId.getValue(), id);
        history.record(tenantId, "POLICY", (UUID) k.get("policy_id"), "CLAIM_EDITED", "Claim details changed");
    }

    /** Moves a claim on. Nothing is paid or posted; the amounts are notes. */
    @Transactional
    public void move(TenantId tenantId, UUID id, String status, String insurerReference, BigDecimal amountSettled, String note) {
        Map<String, Object> k = require(tenantId, id);
        String from = String.valueOf(k.get("status"));
        InsBrokRules.requireClaimMove(from, status, insurerReference, amountSettled, note);
        jdbc.update("UPDATE insbrok_claims SET status = ?, insurer_reference = COALESCE(?, insurer_reference), amount_settled = CASE WHEN ? = 'SETTLED' THEN ? ELSE amount_settled END, "
                + "outcome_note = COALESCE(?, outcome_note), updated_at = now() WHERE tenant_id = ? AND id = ? AND status = ?",
                status, blankToNull(insurerReference), status, amountSettled, blankToNull(note), tenantId.getValue(), id, from);
        history.record(tenantId, "POLICY", (UUID) k.get("policy_id"), "CLAIM_" + status, "Claim " + status.toLowerCase());
    }

    private Map<String, Object> require(TenantId tenantId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT policy_id, client_id, status FROM insbrok_claims WHERE tenant_id = ? AND id = ?", tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokClaim", id.toString());
        access.requireClient(tenantId, (UUID) rows.get(0).get("client_id"));
        return rows.get(0);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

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
 * Endorsements: mid-term changes to a policy, kept as a record of what was asked, sent to the insurer and what came back. Recording or moving
 * one changes nothing on the policy, raises no invoice and posts nothing; staff update the policy separately. It can be edited only while it
 * is still a request; once submitted it is only moved on, and a confirmed or declined one is final. Adviser access applies through the policy's
 * client. The history keeps the type and the new status, never the description or the reason.
 */
@Service
@RequiredArgsConstructor
public class InsBrokEndorsementService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    private static final String SELECT = "SELECT e.id, e.policy_id AS \"policyId\", p.policy_number AS \"policyNumber\", c.client_name AS \"clientName\", e.endorsement_type AS \"endorsementType\", "
            + "e.effective_date AS \"effectiveDate\", e.description, e.premium_change AS \"premiumChange\", e.status, e.insurer_reference AS \"insurerReference\", "
            + "e.decline_reason AS \"declineReason\", e.created_at AS \"createdAt\" FROM insbrok_endorsements e "
            + "JOIN insbrok_policies p ON p.id = e.policy_id AND p.tenant_id = e.tenant_id JOIN insbrok_clients c ON c.id = e.client_id AND c.tenant_id = e.tenant_id WHERE e.tenant_id = ? ";

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, String status) {
        UUID adviser = access.restrictedTo(tenantId);
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = SELECT;
        if (status != null && !status.isBlank()) { sql += "AND e.status = ? "; args.add(status); }
        if (adviser != null) { sql += "AND c.adviser_user_id = ? "; args.add(adviser); }
        return jdbc.queryForList(sql + "ORDER BY e.effective_date DESC, e.created_at DESC LIMIT 500", args.toArray());
    }

    /** Policies a change can be recorded against: active or bound, within the person's access. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> policyOptions(TenantId tenantId) {
        UUID adviser = access.restrictedTo(tenantId);
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = "SELECT p.id, p.policy_number AS \"policyNumber\", c.client_name AS \"clientName\" FROM insbrok_policies p "
                + "JOIN insbrok_clients c ON c.id = p.client_id AND c.tenant_id = p.tenant_id WHERE p.tenant_id = ? AND p.status IN ('ACTIVE','BOUND') ";
        if (adviser != null) { sql += "AND c.adviser_user_id = ? "; args.add(adviser); }
        return jdbc.queryForList(sql + "ORDER BY c.client_name, p.policy_number LIMIT 500", args.toArray());
    }

    @Transactional
    public UUID create(TenantId tenantId, UUID policyId, String type, LocalDate effectiveDate, String description, BigDecimal premiumChange, UUID userId) {
        InsBrokRules.requireEndorsement(type, effectiveDate, description, premiumChange);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT client_id, status FROM insbrok_policies WHERE tenant_id = ? AND id = ?", tenantId.getValue(), policyId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokPolicy", String.valueOf(policyId));
        UUID clientId = (UUID) rows.get(0).get("client_id");
        access.requireClient(tenantId, clientId);
        String status = String.valueOf(rows.get(0).get("status"));
        if (!("ACTIVE".equals(status) || "BOUND".equals(status))) throw new IllegalStateException("A change can only be recorded against an active or bound policy");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_endorsements (id, tenant_id, policy_id, client_id, endorsement_type, effective_date, description, premium_change, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), policyId, clientId, type, Date.valueOf(effectiveDate), description.trim(), premiumChange, userId);
        history.record(tenantId, "POLICY", policyId, "ENDORSEMENT_REQUESTED", "Endorsement requested: " + type.toLowerCase().replace('_', ' '));
        return id;
    }

    /** Edits a request that has not yet gone to the insurer. */
    @Transactional
    public void update(TenantId tenantId, UUID id, String type, LocalDate effectiveDate, String description, BigDecimal premiumChange) {
        Map<String, Object> e = require(tenantId, id);
        if (!"REQUESTED".equals(String.valueOf(e.get("status")))) throw new IllegalStateException("Only a request that has not been submitted can be edited");
        InsBrokRules.requireEndorsement(type, effectiveDate, description, premiumChange);
        jdbc.update("UPDATE insbrok_endorsements SET endorsement_type = ?, effective_date = ?, description = ?, premium_change = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = 'REQUESTED'",
                type, Date.valueOf(effectiveDate), description.trim(), premiumChange, tenantId.getValue(), id);
        history.record(tenantId, "POLICY", (UUID) e.get("policy_id"), "ENDORSEMENT_EDITED", "Endorsement request changed");
    }

    /** Moves an endorsement on. Confirming needs the insurer's reference; declining needs a reason. Nothing on the policy changes. */
    @Transactional
    public void move(TenantId tenantId, UUID id, String status, String insurerReference, String reason) {
        Map<String, Object> e = require(tenantId, id);
        String from = String.valueOf(e.get("status"));
        InsBrokRules.requireEndorsementMove(from, status, insurerReference, reason);
        jdbc.update("UPDATE insbrok_endorsements SET status = ?, insurer_reference = COALESCE(?, insurer_reference), decline_reason = ?, updated_at = now() WHERE tenant_id = ? AND id = ? AND status = ?",
                status, "CONFIRMED".equals(status) ? insurerReference.trim() : null, "DECLINED".equals(status) ? reason.trim() : null, tenantId.getValue(), id, from);
        history.record(tenantId, "POLICY", (UUID) e.get("policy_id"), "ENDORSEMENT_" + status, "Endorsement " + status.toLowerCase());
    }

    private Map<String, Object> require(TenantId tenantId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT policy_id, client_id, status FROM insbrok_endorsements WHERE tenant_id = ? AND id = ?", tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokEndorsement", id.toString());
        access.requireClient(tenantId, (UUID) rows.get(0).get("client_id"));
        return rows.get(0);
    }
}

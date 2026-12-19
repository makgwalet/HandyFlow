package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.model.InsBrokClient;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Leads and a simple pipeline. The company names its own pipeline stages. A lead is open, won or lost; a lost lead keeps its reason and a
 * won lead is linked to the client made from it. Winning creates a client from the lead's name and contact details only: no policy, no
 * invoice and no identity number. Adviser access applies to the lead's owner. The history keeps the stage name and the outcome, never the
 * notes or the lost reason.
 */
@Service
@RequiredArgsConstructor
public class InsBrokLeadService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;
    private final InsBrokClientService clients;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, String status) {
        UUID adviser = access.restrictedTo(tenantId);
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = "SELECT l.id, l.name, l.lead_type AS \"leadType\", l.contact_name AS \"contactName\", l.contact_email AS \"email\", l.contact_phone AS \"phone\", "
                + "l.source, l.interest, l.expected_premium AS \"expectedPremium\", l.notes, l.status, l.lost_reason AS \"lostReason\", "
                + "l.converted_client_id AS \"convertedClientId\", l.created_at AS \"createdAt\", s.id AS \"stageId\", s.name AS \"stageName\" "
                + "FROM insbrok_leads l LEFT JOIN insbrok_client_labels s ON s.id = l.stage_label_id AND s.tenant_id = l.tenant_id WHERE l.tenant_id = ? ";
        if (status != null && !status.isBlank()) { sql += "AND l.status = ? "; args.add(status); }
        if (adviser != null) { sql += "AND l.owner_user_id = ? "; args.add(adviser); }
        sql += "ORDER BY l.created_at DESC LIMIT 500";
        return jdbc.queryForList(sql, args.toArray());
    }

    @Transactional
    public UUID create(TenantId tenantId, String name, String leadType, String contactName, String email, String phone, String source,
                       String interest, BigDecimal expectedPremium, String notes, UUID userId) {
        InsBrokRules.requireLead(name, leadType, email, phone, source, interest, notes, expectedPremium);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_leads (id, tenant_id, name, lead_type, contact_name, contact_email, contact_phone, source, interest, expected_premium, notes, owner_user_id, created_by) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", id, tenantId.getValue(), name.trim(), leadType, blankToNull(contactName), blankToNull(email), blankToNull(phone),
                blankToNull(source), blankToNull(interest), expectedPremium, blankToNull(notes), userId, userId);
        history.record(tenantId, "LEAD", id, "CREATED", "Lead created");
        return id;
    }

    @Transactional
    public void update(TenantId tenantId, UUID id, String name, String leadType, String contactName, String email, String phone, String source,
                       String interest, BigDecimal expectedPremium, String notes) {
        Map<String, Object> lead = require(tenantId, id);
        InsBrokRules.requireOpenLead(String.valueOf(lead.get("status")));
        InsBrokRules.requireLead(name, leadType, email, phone, source, interest, notes, expectedPremium);
        jdbc.update("UPDATE insbrok_leads SET name = ?, lead_type = ?, contact_name = ?, contact_email = ?, contact_phone = ?, source = ?, interest = ?, expected_premium = ?, notes = ?, updated_at = now() "
                + "WHERE tenant_id = ? AND id = ?", name.trim(), leadType, blankToNull(contactName), blankToNull(email), blankToNull(phone), blankToNull(source), blankToNull(interest),
                expectedPremium, blankToNull(notes), tenantId.getValue(), id);
        history.record(tenantId, "LEAD", id, "UPDATED", "Lead details changed");
    }

    /** Moves an open lead to one of the company's pipeline stages, or clears it. */
    @Transactional
    public void setStage(TenantId tenantId, UUID id, UUID labelId) {
        InsBrokRules.requireOpenLead(String.valueOf(require(tenantId, id).get("status")));
        String name = null;
        if (labelId != null) {
            List<String> names = jdbc.queryForList("SELECT name FROM insbrok_client_labels WHERE tenant_id = ? AND id = ? AND kind = 'LEAD_STAGE' AND active", String.class, tenantId.getValue(), labelId);
            if (names.isEmpty()) throw new ResourceNotFoundException("InsBrokClientLabel", labelId.toString());
            name = names.get(0);
        }
        jdbc.update("UPDATE insbrok_leads SET stage_label_id = ?, updated_at = now() WHERE tenant_id = ? AND id = ?", labelId, tenantId.getValue(), id);
        history.record(tenantId, "LEAD", id, "STAGE_SET", name == null ? "Stage cleared" : "Stage set to " + name);
    }

    @Transactional
    public void markLost(TenantId tenantId, UUID id, String reason) {
        InsBrokRules.requireOpenLead(String.valueOf(require(tenantId, id).get("status")));
        InsBrokRules.requireLostReason(reason);
        jdbc.update("UPDATE insbrok_leads SET status = 'LOST', lost_reason = ?, closed_at = now(), updated_at = now() WHERE tenant_id = ? AND id = ?", reason.trim(), tenantId.getValue(), id);
        history.record(tenantId, "LEAD", id, "LOST", "Lead lost");
    }

    /** Wins the lead and creates a client from its name and contact details only. Returns the new client's id. */
    @Transactional
    public UUID markWon(TenantId tenantId, UUID id) {
        Map<String, Object> lead = require(tenantId, id);
        InsBrokRules.requireOpenLead(String.valueOf(lead.get("status")));
        InsBrokClient client = clients.create(tenantId, String.valueOf(lead.get("name")), String.valueOf(lead.get("lead_type")), null,
                (String) lead.get("contact_name"), (String) lead.get("contact_email"), (String) lead.get("contact_phone"), null, null, null);
        jdbc.update("UPDATE insbrok_leads SET status = 'WON', converted_client_id = ?, closed_at = now(), updated_at = now() WHERE tenant_id = ? AND id = ?", client.getId(), tenantId.getValue(), id);
        history.record(tenantId, "LEAD", id, "WON", "Lead won and a client was created");
        return client.getId();
    }

    private Map<String, Object> require(TenantId tenantId, UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT name, lead_type, contact_name, contact_email, contact_phone, status, owner_user_id FROM insbrok_leads WHERE tenant_id = ? AND id = ?", tenantId.getValue(), id);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokLead", id.toString());
        UUID adviser = access.restrictedTo(tenantId);
        if (adviser != null && !adviser.equals(rows.get(0).get("owner_user_id"))) throw new ResourceNotFoundException("InsBrokLead", id.toString());
        return rows.get(0);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A client's onboarding checklist. The company lists what it asks for per client type; nothing is pre-filled, so no legal checklist is
 * implied. Starting onboarding copies the active items onto the client. Items move requested, received, verified or waived; verifying and
 * the final decision are for admins. A decision is only ever added, never edited. A finished checklist is a record of what staff did, not a
 * statement that any legal requirement is met. Nothing here stops a policy being quoted or activated.
 */
@Service
@RequiredArgsConstructor
public class InsBrokOnboardingService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    // ---- what the company asks for ----

    @Transactional(readOnly = true)
    public List<Map<String, Object>> templates(TenantId tenantId) {
        return jdbc.queryForList("SELECT id, client_type AS \"clientType\", item_name AS \"itemName\", description, required FROM insbrok_onboarding_templates "
                + "WHERE tenant_id = ? AND active ORDER BY client_type, created_at LIMIT 500", tenantId.getValue());
    }

    @Transactional
    public UUID addTemplate(TenantId tenantId, String clientType, String itemName, String description, boolean required, UUID userId) {
        InsBrokRules.requireTemplate(clientType, itemName);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_onboarding_templates (id, tenant_id, client_type, item_name, description, required, created_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), clientType, itemName.trim(), blankToNull(description), required, userId);
        history.record(tenantId, "ONBOARDING_SETUP", id, "ITEM_ADDED", "Checklist item added for " + clientType);
        return id;
    }

    /** Stops an item being copied to new clients. Checklists already started keep it. */
    @Transactional
    public void retireTemplate(TenantId tenantId, UUID id) {
        int n = jdbc.update("UPDATE insbrok_onboarding_templates SET active = FALSE WHERE tenant_id = ? AND id = ? AND active", tenantId.getValue(), id);
        if (n == 0) throw new ResourceNotFoundException("InsBrokOnboardingTemplate", id.toString());
        history.record(tenantId, "ONBOARDING_SETUP", id, "ITEM_RETIRED", "Checklist item retired");
    }

    // ---- one client ----

    /** The client's checklist: where it stands, the items, the decisions so far and how many required items are still open. */
    @Transactional(readOnly = true)
    public Map<String, Object> forClient(TenantId tenantId, UUID clientId) {
        access.requireClient(tenantId, clientId);
        boolean started = started(tenantId, clientId);
        List<Map<String, Object>> items = jdbc.queryForList("SELECT id, item_name AS \"itemName\", required, status, evidence_reference AS \"evidenceReference\", "
                + "waive_reason AS \"waiveReason\", received_on AS \"receivedOn\", verified_on AS \"verifiedOn\" FROM insbrok_onboarding_items "
                + "WHERE tenant_id = ? AND client_id = ? ORDER BY created_at, item_name", tenantId.getValue(), clientId);
        List<Map<String, Object>> decisions = jdbc.queryForList("SELECT decision, note, decided_at AS \"decidedAt\" FROM insbrok_onboarding_decisions "
                + "WHERE tenant_id = ? AND client_id = ? ORDER BY decided_at DESC LIMIT 50", tenantId.getValue(), clientId);
        List<InsBrokRules.ItemRow> rows = new ArrayList<>();
        for (Map<String, Object> i : items) rows.add(new InsBrokRules.ItemRow(Boolean.TRUE.equals(i.get("required")), String.valueOf(i.get("status"))));
        String latest = decisions.isEmpty() ? null : String.valueOf(decisions.get(0).get("decision"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", InsBrokRules.onboardingStatus(started, latest));
        out.put("missingRequired", InsBrokRules.missingRequired(rows));
        out.put("items", items);
        out.put("decisions", decisions);
        return out;
    }

    /** Copies the company's active items for this client's type onto the client. Refused when none are set up or it has already started. */
    @Transactional
    public int start(TenantId tenantId, UUID clientId, UUID userId) {
        access.requireClient(tenantId, clientId);
        List<String> type = jdbc.queryForList("SELECT client_type FROM insbrok_clients WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", String.class,
                tenantId.getValue(), clientId);
        if (type.isEmpty()) throw new ResourceNotFoundException("InsBrokClient", clientId.toString());
        if (started(tenantId, clientId)) throw new IllegalStateException("Onboarding has already started for this client");
        List<Map<String, Object>> templates = jdbc.queryForList("SELECT item_name, required FROM insbrok_onboarding_templates WHERE tenant_id = ? AND client_type = ? AND active ORDER BY created_at",
                tenantId.getValue(), type.get(0));
        if (templates.isEmpty()) throw new IllegalStateException("No checklist items are set up for this type of client yet. An admin can add them first.");
        jdbc.update("INSERT INTO insbrok_client_onboarding (client_id, tenant_id, started_by) VALUES (?, ?, ?)", clientId, tenantId.getValue(), userId);
        for (Map<String, Object> t : templates) insertItem(tenantId, clientId, String.valueOf(t.get("item_name")), Boolean.TRUE.equals(t.get("required")), userId);
        history.record(tenantId, "CLIENT", clientId, "ONBOARDING_STARTED", "Onboarding started with " + templates.size() + " checklist items");
        return templates.size();
    }

    /** An extra item for this client only. Onboarding must have started. */
    @Transactional
    public UUID addItem(TenantId tenantId, UUID clientId, String itemName, boolean required, UUID userId) {
        access.requireClient(tenantId, clientId);
        if (!started(tenantId, clientId)) throw new IllegalStateException("Start onboarding first");
        InsBrokRules.requireTemplate("INDIVIDUAL", itemName);
        UUID id = insertItem(tenantId, clientId, itemName.trim(), required, userId);
        history.record(tenantId, "CLIENT", clientId, "ONBOARDING_ITEM_ADDED", "Checklist item added: " + itemName.trim());
        return id;
    }

    /** Moves an item to a new status. Verifying, or taking a verification back, is for admins. */
    @Transactional
    public void changeStatus(TenantId tenantId, UUID itemId, String status, String evidenceReference, String reason, UUID userId) {
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT client_id, item_name, status FROM insbrok_onboarding_items WHERE tenant_id = ? AND id = ?",
                tenantId.getValue(), itemId);
        if (rows.isEmpty()) throw new ResourceNotFoundException("InsBrokOnboardingItem", itemId.toString());
        UUID clientId = (UUID) rows.get(0).get("client_id");
        access.requireClient(tenantId, clientId);
        String from = String.valueOf(rows.get(0).get("status"));
        InsBrokRules.requireItemChange(from, status, evidenceReference, reason);
        if (InsBrokRules.itemChangeNeedsAdmin(from, status)) InsBrokAccessService.requireAdmin("Only an admin can verify an item or take a verification back.");
        LocalDate today = LocalDate.now();
        jdbc.update("UPDATE insbrok_onboarding_items SET status = ?, evidence_reference = COALESCE(?, evidence_reference), waive_reason = ?, "
                + "received_on = CASE WHEN ? = 'RECEIVED' THEN ? ELSE received_on END, verified_on = CASE WHEN ? = 'VERIFIED' THEN ? ELSE NULL END, "
                + "verified_by = CASE WHEN ? = 'VERIFIED' THEN ? ELSE NULL END, updated_by = ?, updated_at = now() WHERE tenant_id = ? AND id = ?",
                status, blankToNull(evidenceReference), "WAIVED".equals(status) ? reason.trim() : null,
                status, Date.valueOf(today), status, Date.valueOf(today), status, userId, userId, tenantId.getValue(), itemId);
        history.record(tenantId, "CLIENT", clientId, "ONBOARDING_ITEM", rows.get(0).get("item_name") + ": " + from.toLowerCase() + " to " + status.toLowerCase());
    }

    /** Records a decision. It is only ever added. Approving needs every required item verified or waived; the others need a reason. */
    @Transactional
    public void decide(TenantId tenantId, UUID clientId, String decision, String note, UUID userId) {
        access.requireClient(tenantId, clientId);
        InsBrokAccessService.requireAdmin("Only an admin can decide on a client's onboarding.");
        if (!started(tenantId, clientId)) throw new IllegalStateException("Start onboarding first");
        int missing = missingRequired(tenantId, clientId);
        InsBrokRules.requireDecision(decision, note, missing);
        jdbc.update("INSERT INTO insbrok_onboarding_decisions (id, tenant_id, client_id, decision, note, decided_by) VALUES (?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), tenantId.getValue(), clientId, decision, blankToNull(note), userId);
        history.record(tenantId, "CLIENT", clientId, "ONBOARDING_DECISION", "Onboarding " + decision.toLowerCase().replace('_', ' '));
    }

    // ---- helpers ----

    private int missingRequired(TenantId tenantId, UUID clientId) {
        List<InsBrokRules.ItemRow> rows = jdbc.query("SELECT required, status FROM insbrok_onboarding_items WHERE tenant_id = ? AND client_id = ?",
                (rs, n) -> new InsBrokRules.ItemRow(rs.getBoolean(1), rs.getString(2)), tenantId.getValue(), clientId);
        return InsBrokRules.missingRequired(rows);
    }

    private boolean started(TenantId tenantId, UUID clientId) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM insbrok_client_onboarding WHERE tenant_id = ? AND client_id = ?", Integer.class, tenantId.getValue(), clientId);
        return n != null && n > 0;
    }

    private UUID insertItem(TenantId tenantId, UUID clientId, String name, boolean required, UUID userId) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO insbrok_onboarding_items (id, tenant_id, client_id, item_name, required, updated_by) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), clientId, name, required, userId);
        return id;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}

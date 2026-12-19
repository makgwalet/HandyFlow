package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * An append-only record of who did what. Rows are only ever added: there is no update or delete here. The summary should hold money,
 * dates and field names, never an identity number or contact detail.
 */
@Service
@RequiredArgsConstructor
public class InsBrokHistoryService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;

    /** Adds a row in the caller's transaction, so a change and its record stand or fall together. */
    @Transactional
    public void record(TenantId tenantId, String entityType, UUID entityId, String action, String summary) {
        if (summary == null || summary.isBlank()) return;
        jdbc.update("INSERT INTO insbrok_history (id, tenant_id, entity_type, entity_id, action, summary, actor_id) VALUES (?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), tenantId.getValue(), entityType, entityId, action,
                summary.length() > 500 ? summary.substring(0, 497) + "..." : summary, actor());
    }

    /** The person making the change, or null for the system itself (a scheduled job) or a support session with no user. */
    private static UUID actor() {
        try {
            return TenantContext.getCurrentUserId();
        } catch (IllegalStateException e) {
            return null;
        }
    }

    /**
     * Newest first. With an entity, only that record's history; without, the most recent changes across the brokerage. Someone limited by adviser or
     * branch access sees the history only of clients, policies, commission invoices and leads they can see; setup and other records are for admins
     * and people who see every client.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, String entityType, UUID entityId) {
        boolean limited = access.scope(tenantId).limited();
        String base = "SELECT h.id, h.entity_type AS \"entityType\", h.entity_id AS \"entityId\", h.action, h.summary, "
                + "h.created_at AS \"createdAt\", NULLIF(TRIM(COALESCE(u.first_name, '') || ' ' || COALESCE(u.last_name, '')), '') AS \"actorName\" "
                + "FROM insbrok_history h LEFT JOIN users u ON u.id = h.actor_id WHERE h.tenant_id = ? ";
        if (entityType != null && entityId != null) {
            if (limited) requireVisible(tenantId, entityType, entityId);
            return jdbc.queryForList(base + "AND h.entity_type = ? AND h.entity_id = ? ORDER BY h.created_at DESC, h.id LIMIT 200",
                    tenantId.getValue(), entityType, entityId);
        }
        List<Object> args = new ArrayList<>();
        args.add(tenantId.getValue());
        String sql = base;
        if (limited) {
            List<Object> inner = new ArrayList<>();
            String clients = "SELECT c.id FROM insbrok_clients c WHERE c.tenant_id = ? " + scopedArgs(tenantId, inner, "c", false);
            List<Object> clientArgs = new ArrayList<>(inner);
            inner.clear();
            String policies = "SELECT p.id FROM insbrok_policies p JOIN insbrok_clients c ON c.id = p.client_id AND c.tenant_id = p.tenant_id WHERE p.tenant_id = ? " + scopedArgs(tenantId, inner, "c", false);
            List<Object> policyArgs = new ArrayList<>(inner);
            inner.clear();
            String invoices = "SELECT i.id FROM insbrok_commission_invoices i JOIN insbrok_clients c ON c.id = i.client_id AND c.tenant_id = i.tenant_id WHERE i.tenant_id = ? " + scopedArgs(tenantId, inner, "c", false);
            List<Object> invoiceArgs = new ArrayList<>(inner);
            inner.clear();
            String leads = "SELECT l.id FROM insbrok_leads l WHERE l.tenant_id = ? " + scopedArgs(tenantId, inner, "l", true);
            List<Object> leadArgs = new ArrayList<>(inner);
            sql += "AND ((h.entity_type = 'CLIENT' AND h.entity_id IN (" + clients + ")) "
                    + "OR (h.entity_type = 'POLICY' AND h.entity_id IN (" + policies + ")) "
                    + "OR (h.entity_type = 'COMMISSION_INVOICE' AND h.entity_id IN (" + invoices + ")) "
                    + "OR (h.entity_type = 'LEAD' AND h.entity_id IN (" + leads + "))) ";
            for (List<Object> part : List.of(clientArgs, policyArgs, invoiceArgs, leadArgs)) { args.add(tenantId.getValue()); args.addAll(part); }
        }
        return jdbc.queryForList(sql + "ORDER BY h.created_at DESC, h.id LIMIT 100", args.toArray());
    }

    /** The limit text for a client or lead table, with its values added to args. */
    private String scopedArgs(TenantId tenantId, List<Object> args, String alias, boolean lead) {
        return lead ? access.leadScope(tenantId, alias, args) : access.clientScope(tenantId, alias, args);
    }

    /** A limited person may read the history of a record only when they can see the client or lead it belongs to. Anything else is not theirs to read. */
    private void requireVisible(TenantId tenantId, String entityType, UUID entityId) {
        switch (entityType) {
            case "CLIENT" -> access.requireClient(tenantId, entityId);
            case "POLICY" -> access.requireClient(tenantId, ownerOf("SELECT client_id FROM insbrok_policies WHERE tenant_id = ? AND id = ?", tenantId, entityId));
            case "COMMISSION_INVOICE" -> access.requireClient(tenantId, ownerOf("SELECT client_id FROM insbrok_commission_invoices WHERE tenant_id = ? AND id = ?", tenantId, entityId));
            case "LEAD" -> {
                List<UUID> owner = jdbc.queryForList("SELECT owner_user_id FROM insbrok_leads WHERE tenant_id = ? AND id = ?", UUID.class, tenantId.getValue(), entityId);
                if (owner.isEmpty()) throw new za.co.handyflow.platform.shared.ResourceNotFoundException("InsBrokLead", entityId.toString());
                access.requireLeadOwner(tenantId, owner.get(0), entityId);
            }
            default -> throw new org.springframework.security.access.AccessDeniedException("This history is for admins and people who can see every client.");
        }
    }

    private UUID ownerOf(String sql, TenantId tenantId, UUID id) {
        List<UUID> rows = jdbc.queryForList(sql, UUID.class, tenantId.getValue(), id);
        if (rows.isEmpty()) throw new za.co.handyflow.platform.shared.ResourceNotFoundException("InsBrokHistory", id.toString());
        return rows.get(0);
    }
}

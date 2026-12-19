package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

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

    /** Newest first. With an entity, only that record's history; without, the most recent changes across the brokerage. */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(TenantId tenantId, String entityType, UUID entityId) {
        String base = "SELECT h.id, h.entity_type AS \"entityType\", h.entity_id AS \"entityId\", h.action, h.summary, "
                + "h.created_at AS \"createdAt\", NULLIF(TRIM(COALESCE(u.first_name, '') || ' ' || COALESCE(u.last_name, '')), '') AS \"actorName\" "
                + "FROM insbrok_history h LEFT JOIN users u ON u.id = h.actor_id WHERE h.tenant_id = ? ";
        if (entityType != null && entityId != null) {
            return jdbc.queryForList(base + "AND h.entity_type = ? AND h.entity_id = ? ORDER BY h.created_at DESC, h.id LIMIT 200",
                    tenantId.getValue(), entityType, entityId);
        }
        return jdbc.queryForList(base + "ORDER BY h.created_at DESC, h.id LIMIT 100", tenantId.getValue());
    }
}

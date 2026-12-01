package za.co.handyflow.platform.crm.application.internal;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.crm.domain.model.WebhookEvent;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Writes the messages that are to be sent. When a change is being saved this runs inside the same database transaction, so a change that is
 * rolled back leaves no message behind, and a change that is saved cannot lose its message to a restart.
 */
@Component
@RequiredArgsConstructor
public class WebhookOutbox {
    private final JdbcTemplate jdbc;

    /** One waiting message per webhook. Returns how many were written. */
    public int enqueue(TenantId tenantId, List<UUID> webhookIds, WebhookEvent event, String body) {
        for (UUID webhookId : webhookIds) {
            jdbc.update("INSERT INTO crm_webhook_outbox (id, tenant_id, webhook_id, event, payload) VALUES (?, ?, ?, ?, ?)",
                    UUID.randomUUID(), tenantId.getValue(), webhookId, event.name(), body);
        }
        return webhookIds.size();
    }
}

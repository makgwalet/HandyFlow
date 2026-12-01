package za.co.handyflow.platform.crm.application.internal;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import za.co.handyflow.platform.crm.domain.model.AuditAction;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;
import za.co.handyflow.platform.crm.domain.model.WebhookEvent;
import za.co.handyflow.platform.crm.domain.repository.WebhookRepository;
import za.co.handyflow.platform.crm.dto.WebhookMessageResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

/** The messages that did not get through, and sending one again. */
@Service
@RequiredArgsConstructor
public class WebhookMessageService {
    private static final int LIMIT = 50;

    private final JdbcTemplate jdbc;
    private final WebhookRepository webhooks;
    private final WebhookDispatcher dispatcher;
    private final CrmAuditService audit;

    /** Failed messages and ones waiting for another try, newest first. Only this tenant's. */
    @Transactional(readOnly = true)
    public List<WebhookMessageResponse> failed(TenantId tenantId) {
        return jdbc.query("""
                SELECT o.id, o.webhook_id, w.name, o.event, o.status, o.attempts, o.last_status_code, o.last_detail, o.created_at
                  FROM crm_webhook_outbox o LEFT JOIN crm_webhooks w ON w.id = o.webhook_id AND w.deleted_at IS NULL
                 WHERE o.tenant_id = ? AND o.status IN ('DEAD', 'RETRY')
                 ORDER BY o.created_at DESC, o.id LIMIT ?""",
                (rs, n) -> {
                    String status = rs.getString(5);
                    return new WebhookMessageResponse(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3) == null ? "Deleted webhook" : rs.getString(3),
                            WebhookEvent.valueOf(rs.getString(4)), status, CrmOutboxRules.label(status), rs.getInt(6),
                            (Integer) rs.getObject(7), rs.getString(8), rs.getTimestamp(9).toInstant(), CrmOutboxRules.canResend(status));
                }, tenantId.getValue(), LIMIT);
    }

    /** Puts a given-up message back in the queue with a fresh set of attempts and the same delivery id, so a receiver that did get it can tell. */
    @Transactional
    public void resend(TenantId tenantId, UUID id) {
        UUID webhookId = jdbc.query("SELECT webhook_id FROM crm_webhook_outbox WHERE id = ? AND tenant_id = ?",
                (rs, n) -> rs.getObject(1, UUID.class), id, tenantId.getValue()).stream().findFirst().orElse(null);
        if (webhookId == null) throw new ResourceNotFoundException("Webhook message", id.toString());
        var w = webhooks.findActiveById(tenantId, webhookId).orElseThrow(() -> new IllegalArgumentException("The webhook for this message has been deleted"));
        if (!w.isActive() || w.isSuspended()) throw new IllegalArgumentException("The webhook is turned off or suspended. Save it again to turn it back on, then send this message again.");
        int changed = jdbc.update("""
                UPDATE crm_webhook_outbox SET status = 'PENDING', attempts = 0, next_attempt_at = now(), last_detail = NULL, last_status_code = NULL
                 WHERE id = ? AND tenant_id = ? AND status = 'DEAD'""", id, tenantId.getValue());
        if (changed == 0) throw new IllegalArgumentException("Only a message that failed can be sent again");
        audit.record(tenantId, AuditEntity.INTEGRATION, w.getId(), w.getName(), AuditAction.UPDATED, "Failed message sent again");
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { dispatcher.wake(); }
            });
        } else {
            dispatcher.wake();
        }
    }
}

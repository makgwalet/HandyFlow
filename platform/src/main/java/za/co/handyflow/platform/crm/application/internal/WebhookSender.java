package za.co.handyflow.platform.crm.application.internal;

import java.net.InetAddress;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.crm.domain.model.AuditAction;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;
import za.co.handyflow.platform.crm.domain.model.CrmWebhookDelivery;
import za.co.handyflow.platform.crm.domain.model.Webhook;
import za.co.handyflow.platform.crm.domain.model.WebhookEvent;
import za.co.handyflow.platform.crm.domain.repository.CrmWebhookDeliveryRepository;
import za.co.handyflow.platform.crm.domain.repository.WebhookRepository;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Makes one call to a webhook receiver and writes down how it went. Used by the outbox worker and by the "send a test" button.
 * The receiver has 5 seconds, redirects are not followed, and an address that points inside a network is refused at send time too.
 */
@Component
public class WebhookSender {
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    private final WebhookRepository webhookRepository;
    private final CrmWebhookDeliveryRepository deliveryRepository;
    private final CrmAuditService audit;
    private final TransactionTemplate tx;

    public WebhookSender(WebhookRepository webhookRepository, CrmWebhookDeliveryRepository deliveryRepository, CrmAuditService audit, PlatformTransactionManager txManager) {
        this.webhookRepository = webhookRepository;
        this.deliveryRepository = deliveryRepository;
        this.audit = audit;
        this.tx = new TransactionTemplate(txManager);
    }

    /** Makes the call. Never throws: every problem becomes a failed delivery with a readable detail. */
    public CrmWebhookDelivery send(Webhook w, WebhookEvent event, String body, String deliveryId) {
        try {
            WebhookRules.checkUrl(w.getUrl());
            URI uri = URI.create(w.getUrl());
            // One lookup, checked, and the call goes to that same address: a second lookup could answer differently.
            InetAddress[] found = InetAddress.getAllByName(uri.getHost());
            for (InetAddress a : found) {
                if (WebhookRules.isBlocked(a)) return CrmWebhookDelivery.of(w.getTenantId(), w.getId(), event, false, null, "The address points inside a private network, so it was not called");
            }
            long now = Instant.now().getEpochSecond();
            java.util.Map<String, String> headers = new java.util.LinkedHashMap<>();
            headers.put("Content-Type", "application/json"); headers.put("User-Agent", "HandyFlow-Webhooks/1");
            headers.put("X-HandyFlow-Event", event.name()); headers.put("X-HandyFlow-Delivery", deliveryId);
            headers.put("X-HandyFlow-Signature", WebhookRules.sign(w.getSecret(), body));
            headers.put("X-HandyFlow-Timestamp", Long.toString(now));
            headers.put("X-HandyFlow-Signature-V2", WebhookRules.signWithTimestamp(w.getSecret(), now, body));
            int code = PinnedPost.post(uri, found[0], headers, body, TIMEOUT, PinnedPost.TLS);
            return CrmWebhookDelivery.of(w.getTenantId(), w.getId(), event, code >= 200 && code < 300, code, WebhookRules.statusText(code));
        } catch (java.net.SocketTimeoutException e) {
            return CrmWebhookDelivery.of(w.getTenantId(), w.getId(), event, false, null, "The receiver did not answer within 5 seconds");
        } catch (Exception e) {
            return CrmWebhookDelivery.of(w.getTenantId(), w.getId(), event, false, null, "Could not reach the address: " + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()));
        }
    }

    /** Saves the attempt, updates the webhook's failure count (a test, or an attempt that will be repeated, does not count against it) and trims old log lines. */
    public void record(UUID webhookId, TenantId tenantId, CrmWebhookDelivery d, boolean notCounted) {
        tx.executeWithoutResult(s -> {
            deliveryRepository.save(d);
            deliveryRepository.deleteOlderThan(webhookId, Instant.now().minus(Duration.ofDays(30)));
            webhookRepository.findActiveById(tenantId, webhookId).ifPresent(w -> {
                boolean wasSuspended = w.isSuspended();
                if (!notCounted) w.recordResult("DONE".equals(d.getOutcome()));
                webhookRepository.save(w);
                if (!wasSuspended && w.isSuspended()) audit.record(tenantId, AuditEntity.INTEGRATION, w.getId(), w.getName(), AuditAction.STOPPED, "Suspended after " + Webhook.SUSPEND_AFTER + " failures in a row");
            });
        });
    }
}

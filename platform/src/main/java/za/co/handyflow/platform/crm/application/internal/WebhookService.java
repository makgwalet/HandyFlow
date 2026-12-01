package za.co.handyflow.platform.crm.application.internal;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.time.Instant;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.crm.domain.model.AuditAction;
import za.co.handyflow.platform.crm.domain.model.AuditEntity;
import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.crm.domain.model.Opportunity;
import za.co.handyflow.platform.crm.domain.model.Webhook;
import za.co.handyflow.platform.crm.domain.model.CrmWebhookDelivery;
import za.co.handyflow.platform.crm.domain.model.WebhookEvent;
import za.co.handyflow.platform.crm.domain.repository.CrmWebhookDeliveryRepository;
import za.co.handyflow.platform.crm.domain.repository.WebhookRepository;
import za.co.handyflow.platform.crm.dto.CreatedWebhookResponse;
import za.co.handyflow.platform.crm.dto.WebhookDeliveryResponse;
import za.co.handyflow.platform.crm.dto.WebhookRequest;
import za.co.handyflow.platform.crm.dto.WebhookResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Outgoing webhooks. publish() is called next to the change it reports; it writes the message to the outbox (in the change's own transaction,
 * so a rolled-back change tells nobody and a saved one is not lost to a restart), wakes the sender once the change commits, and never throws.
 * The sending, the retries and the log are in {@link WebhookDispatcher} and {@link WebhookSender}. After 10 failures in a row a webhook is suspended.
 */
@Slf4j
@Service("crmWebhookService")
public class WebhookService {
    private static final SecureRandom RANDOM = new SecureRandom();

    private final WebhookRepository webhookRepository;
    private final CrmWebhookDeliveryRepository deliveryRepository;
    private final CrmAuditService audit;
    private final ObjectMapper mapper;
    private final TransactionTemplate tx;
    private final WebhookSender sender;
    private final WebhookOutbox outbox;
    private final WebhookDispatcher dispatcher;

    public WebhookService(WebhookRepository webhookRepository, CrmWebhookDeliveryRepository deliveryRepository, CrmAuditService audit, ObjectMapper mapper,
                          PlatformTransactionManager txManager, WebhookSender sender, WebhookOutbox outbox, WebhookDispatcher dispatcher) {
        this.webhookRepository = webhookRepository;
        this.deliveryRepository = deliveryRepository;
        this.audit = audit;
        this.mapper = mapper;
        this.tx = new TransactionTemplate(txManager);
        this.sender = sender;
        this.outbox = outbox;
        this.dispatcher = dispatcher;
    }

    // ── admin ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<WebhookResponse> list(TenantId tenantId) {
        return webhookRepository.findAllActive(tenantId).stream().map(WebhookService::toResponse).toList();
    }

    @Transactional
    public CreatedWebhookResponse create(TenantId tenantId, WebhookRequest req) {
        WebhookRules.check(req.name(), req.url(), req.events());
        if (webhookRepository.findAllActive(tenantId).size() >= WebhookRules.MAX_WEBHOOKS) throw new IllegalArgumentException("At most " + WebhookRules.MAX_WEBHOOKS + " webhooks");
        String secret = newSecret();
        var w = webhookRepository.save(Webhook.create(tenantId, req.name(), req.url(), secret, WebhookRules.joinEvents(req.events()), req.active() == null || req.active()));
        audit.record(tenantId, AuditEntity.INTEGRATION, w.getId(), w.getName(), AuditAction.CREATED, "Webhook to " + hostOf(w.getUrl()));
        return new CreatedWebhookResponse(toResponse(w), secret);
    }

    private static String newSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return "whsec_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Gives the webhook a new signing secret, shown once. The old secret stops working immediately, so the receiver must be updated. */
    @Transactional
    public CreatedWebhookResponse rotateSecret(TenantId tenantId, UUID id) {
        var w = require(tenantId, id);
        String secret = newSecret();
        w.rotateSecret(secret);
        webhookRepository.save(w);
        audit.record(tenantId, AuditEntity.INTEGRATION, id, w.getName(), AuditAction.KEY_CREATED, "Signing secret replaced");
        return new CreatedWebhookResponse(toResponse(w), secret);
    }

    @Transactional
    public WebhookResponse update(TenantId tenantId, UUID id, WebhookRequest req) {
        var w = require(tenantId, id);
        WebhookRules.check(req.name(), req.url(), req.events());
        w.change(req.name(), req.url(), WebhookRules.joinEvents(req.events()), req.active() == null || req.active());
        audit.record(tenantId, AuditEntity.INTEGRATION, id, w.getName(), AuditAction.UPDATED, w.isActive() ? "Webhook to " + hostOf(w.getUrl()) : "Turned off");
        return toResponse(webhookRepository.save(w));
    }

    @Transactional
    public void delete(TenantId tenantId, UUID id) {
        var w = require(tenantId, id);
        w.softDelete();
        webhookRepository.save(w);
        audit.record(tenantId, AuditEntity.INTEGRATION, id, w.getName(), AuditAction.DELETED, null);
    }

    @Transactional(readOnly = true)
    public List<WebhookDeliveryResponse> recentDeliveries(TenantId tenantId, int limit) {
        Map<UUID, String> names = new LinkedHashMap<>();
        webhookRepository.findAllActive(tenantId).forEach(w -> names.put(w.getId(), w.getName()));
        return deliveryRepository.findRecent(tenantId, PageRequest.of(0, Math.max(1, Math.min(limit, 200)))).stream()
                .map(d -> new WebhookDeliveryResponse(d.getId(), d.getWebhookId(), names.getOrDefault(d.getWebhookId(), "Deleted webhook"), d.getEvent(), d.getOutcome(), d.getStatusCode(), d.getDetail(), d.getSentAt())).toList();
    }

    /** Sends a ping now and answers with how it went, so a person can check the address and the signature before relying on it. */
    public WebhookDeliveryResponse test(TenantId tenantId, UUID id) {
        Webhook w = tx.execute(s -> require(tenantId, id));
        String body = body(WebhookEvent.PING, Map.of("message", "This is a test from HandyFlow."));
        CrmWebhookDelivery d = sender.send(w, WebhookEvent.PING, body, UUID.randomUUID().toString());
        sender.record(w.getId(), tenantId, d, true);
        return new WebhookDeliveryResponse(d.getId(), w.getId(), w.getName(), d.getEvent(), d.getOutcome(), d.getStatusCode(), d.getDetail(), d.getSentAt());
    }

    // ── publishing ──────────────────────────────────────────────────────────

    /** Tells every active webhook that listens for this event. Never throws. */
    public void publish(TenantId tenantId, WebhookEvent event, Customer lead) {
        publishData(tenantId, event, lead.getId(), () -> customerData(lead));
    }

    /** The same for an opportunity: its own fields, and the customer's name and id. Never throws. */
    public void publishOpportunity(TenantId tenantId, WebhookEvent event, Opportunity o, String customerName) {
        publishData(tenantId, event, o.getId(), () -> opportunityData(o, customerName));
    }

    private void publishData(TenantId tenantId, WebhookEvent event, UUID subjectId, java.util.function.Supplier<Map<String, Object>> data) {
        try {
            List<UUID> hooks = webhookRepository.findAllActive(tenantId).stream()
                    .filter(w -> w.isActive() && !w.isSuspended() && WebhookRules.parseEvents(w.getEvents()).contains(event)).map(Webhook::getId).toList();
            if (hooks.isEmpty()) return;
            // Written in the caller's own transaction when there is one: a change that is rolled back leaves no message, and a saved change keeps its message through a restart.
            outbox.enqueue(tenantId, hooks, event, body(event, data.get()));
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override public void afterCommit() { dispatcher.wake(); }
                });
            } else {
                dispatcher.wake();
            }
        } catch (Exception e) {
            log.warn("[CRM] Webhooks for {} on {} tenant={} could not be queued: {}", event, subjectId, tenantId, e.getMessage());
        }
    }

    private String body(WebhookEvent event, Map<String, Object> data) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("event", event.name());
        m.put("occurredAt", Instant.now().toString());
        m.put("data", data);
        try {
            return mapper.writeValueAsString(m);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write the message", e);
        }
    }

    private static Map<String, Object> customerData(Customer c) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("id", c.getId());
        d.put("name", c.getName());
        d.put("email", c.getEmail());
        d.put("phone", c.getPhone());
        d.put("type", c.getCustomerType() == null ? null : c.getCustomerType().name());
        d.put("stage", c.getPipelineStage() == null ? null : c.getPipelineStage().name());
        d.put("source", c.getLeadSource() == null ? null : c.getLeadSource().name());
        d.put("dealValue", c.getDealValue());
        d.put("ownerId", c.getOwnerId());
        return d;
    }

    private static Map<String, Object> opportunityData(Opportunity o, String customerName) {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("id", o.getId());
        d.put("name", o.getName());
        d.put("customerId", o.getCustomerId());
        d.put("customerName", customerName);
        d.put("stage", o.getStage() == null ? null : o.getStage().name());
        d.put("amount", o.getAmount());
        d.put("expectedCloseDate", o.getExpectedCloseDate());
        d.put("ownerId", o.getOwnerId());
        d.put("lostReason", o.getLostReason() == null ? null : o.getLostReason().name());
        return d;
    }

    private Webhook require(TenantId tenantId, UUID id) {
        return webhookRepository.findActiveById(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("Webhook", id.toString()));
    }

    private static String hostOf(String url) {
        try { return URI.create(url.strip()).getHost(); } catch (Exception e) { return "the address"; }
    }

    static WebhookResponse toResponse(Webhook w) {
        return new WebhookResponse(w.getId(), w.getName(), w.getUrl(), WebhookRules.parseEvents(w.getEvents()), w.isActive(), w.isSuspended(), w.getConsecutiveFailures(), w.getLastDeliveryAt());
    }
}

package za.co.handyflow.platform.crm.application.internal;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.crm.application.internal.CrmOutboxRules.Decision;
import za.co.handyflow.platform.crm.domain.model.CrmWebhookDelivery;
import za.co.handyflow.platform.crm.domain.model.Webhook;
import za.co.handyflow.platform.crm.domain.model.WebhookEvent;
import za.co.handyflow.platform.crm.domain.repository.WebhookRepository;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Sends what is in the outbox. {@link #wake()} is called when a change commits, so a new message goes out within moments; a timer also runs
 * every 15 seconds for retries and for anything a restart interrupted. A batch is claimed with a short lease (so two servers never send the
 * same message), each message is sent once per pass, and the answer is written down: delivered, tried again later, or given up. Nothing
 * here throws out of the scheduler.
 */
@Slf4j
@Component
public class WebhookDispatcher {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.SchedulerLease lease;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final WebhookRepository webhooks;
    private final WebhookSender sender;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "crm-webhook-outbox");
        t.setDaemon(true);
        return t;
    });
    /** True while a pass is queued or running; a second wake-up in that time adds nothing. */
    private final AtomicBoolean queued = new AtomicBoolean(false);

    public WebhookDispatcher(JdbcTemplate jdbc, PlatformTransactionManager txManager, WebhookRepository webhooks, WebhookSender sender) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.webhooks = webhooks;
        this.sender = sender;
    }

    @PreDestroy
    void stop() { worker.shutdown(); }

    /** A message is waiting: send soon, off the caller's thread. */
    public void wake() {
        if (!queued.compareAndSet(false, true)) return;
        try {
            worker.execute(() -> {
                queued.set(false);
                deliverDue();
            });
        } catch (RejectedExecutionException e) {
            queued.set(false);
        }
    }

    /** A message claimed for sending. */
    record Due(UUID id, UUID tenantId, UUID webhookId, WebhookEvent event, String body, int attemptNo) {}

    @Scheduled(fixedDelayString = "${handyflow.crm.webhook-sync-ms:15000}", initialDelayString = "${handyflow.crm.webhook-initial-ms:45000}")
    public void deliverDue() {
        SchedulerLease.run(lease, "crm-webhook-deliveries", Duration.ofMinutes(10), this::deliverDueNow);
    }

    void deliverDueNow() {
        try {
            int n = runOnce();
            if (n > 0) log.debug("[CRM] Webhook worker handled {} message(s)", n);
            tidy();
        } catch (Exception e) {
            log.error("[CRM] Webhook worker failed: {}", e.getMessage(), e);
        }
    }

    /** Claims and sends one batch. Returns how many were attempted. */
    int runOnce() {
        List<Due> due = claim();
        for (Due d : due) {
            try {
                attempt(d);
            } catch (Exception e) {
                log.warn("[CRM] Webhook message {} could not be handled: {}", d.id(), e.getMessage());
            }
        }
        return due.size();
    }

    /** Takes due messages and pushes their next attempt out by the lease, so they are not claimed again while being sent. */
    List<Due> claim() {
        return tx.execute(s -> {
            List<Due> rows = jdbc.query("""
                    SELECT o.id, o.tenant_id, o.webhook_id, o.event, o.payload, o.attempts + 1
                      FROM crm_webhook_outbox o JOIN crm_webhooks w ON w.id = o.webhook_id
                     WHERE o.status IN ('PENDING', 'RETRY') AND o.next_attempt_at <= now()
                       AND w.deleted_at IS NULL AND w.active = TRUE AND w.suspended_at IS NULL
                     ORDER BY o.next_attempt_at, o.id LIMIT ? FOR UPDATE OF o SKIP LOCKED""",
                    (rs, n) -> new Due(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                            WebhookEvent.valueOf(rs.getString(4)), rs.getString(5), rs.getInt(6)), CrmOutboxRules.BATCH);
            for (Due d : rows) {
                jdbc.update("UPDATE crm_webhook_outbox SET next_attempt_at = ?, attempts = attempts + 1, last_attempt_at = now() WHERE id = ?",
                        Timestamp.from(Instant.now().plus(CrmOutboxRules.LEASE)), d.id());
            }
            return rows;
        });
    }

    /** One try: send, write the attempt in the webhook's log, and settle the message. */
    private void attempt(Due d) {
        TenantId tenantId = TenantId.of(d.tenantId());
        Webhook w = webhooks.findActiveById(tenantId, d.webhookId()).orElse(null);
        if (w == null || !w.isActive() || w.isSuspended()) {
            // turned off, suspended or deleted between the claim and now: give the message back untouched
            jdbc.update("UPDATE crm_webhook_outbox SET next_attempt_at = now(), attempts = attempts - 1 WHERE id = ?", d.id());
            return;
        }
        CrmWebhookDelivery result = sender.send(w, d.event(), d.body(), d.id().toString());
        boolean ok = "DONE".equals(result.getOutcome());
        Decision decision = CrmOutboxRules.decide(ok, d.attemptNo(), result.getStatusCode(), result.getDetail());
        CrmWebhookDelivery logged = result;
        if (d.attemptNo() > 1 || decision == Decision.RETRY) {
            logged = CrmWebhookDelivery.of(tenantId, w.getId(), d.event(), ok, result.getStatusCode(),
                    "Attempt " + d.attemptNo() + " of " + WebhookRules.MAX_ATTEMPTS + ": " + result.getDetail());
        }
        // an attempt that will be repeated does not count against the webhook's run of failures
        sender.record(w.getId(), tenantId, logged, decision == Decision.RETRY);
        settle(d, decision, result);
    }

    private void settle(Due d, Decision decision, CrmWebhookDelivery r) {
        String detail = r.getDetail() == null ? null : r.getDetail().length() > 300 ? r.getDetail().substring(0, 300) : r.getDetail();
        switch (decision) {
            case DELIVERED -> jdbc.update("UPDATE crm_webhook_outbox SET status = 'DELIVERED', delivered_at = now(), last_status_code = ?, last_detail = ?, last_attempt_at = now() WHERE id = ?",
                    r.getStatusCode(), detail, d.id());
            case RETRY -> jdbc.update("UPDATE crm_webhook_outbox SET status = 'RETRY', next_attempt_at = ?, last_status_code = ?, last_detail = ?, last_attempt_at = now() WHERE id = ?",
                    Timestamp.from(Instant.now().plus(CrmOutboxRules.delay(d.attemptNo()))), r.getStatusCode(), detail, d.id());
            case DEAD -> jdbc.update("UPDATE crm_webhook_outbox SET status = 'DEAD', last_status_code = ?, last_detail = ?, last_attempt_at = now() WHERE id = ?",
                    r.getStatusCode(), detail, d.id());
        }
    }

    /** Removes finished messages after 30 days, and gives up on one still waiting after that long (its webhook has been off all that time). */
    void tidy() {
        tx.executeWithoutResult(s -> {
            jdbc.update("DELETE FROM crm_webhook_outbox WHERE status IN ('DELIVERED', 'DEAD') AND created_at < now() - make_interval(days => ?)", CrmOutboxRules.KEEP_DAYS);
            jdbc.update("UPDATE crm_webhook_outbox SET status = 'DEAD', last_detail = 'Not sent: the webhook was turned off or suspended' WHERE status IN ('PENDING', 'RETRY') AND created_at < now() - make_interval(days => ?)", CrmOutboxRules.KEEP_DAYS);
        });
    }
}

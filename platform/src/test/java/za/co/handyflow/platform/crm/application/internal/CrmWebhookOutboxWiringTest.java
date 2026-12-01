package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The outbox is wired in the way its pieces rely on. Reads the source; nothing here runs Spring or a database. */
class CrmWebhookOutboxWiringTest {
    private static final String BASE = "src/main/java/za/co/handyflow/platform/crm/application/internal/";
    private static String read(String f) throws Exception { return Files.readString(Path.of(BASE + f)); }

    @Test void publishingWritesToTheOutboxAndWakesTheWorkerOnlyAfterCommit() throws Exception {
        String s = read("WebhookService.java");
        assertThat(s.contains("outbox.enqueue(tenantId, hooks, event, body(event, data.get()))")).isTrue();
        assertThat(s.contains("@Override public void afterCommit() { dispatcher.wake(); }")).isTrue();
        // no in-memory queue is left
        assertThat(s.contains("ThreadPoolExecutor")).isFalse();
        assertThat(s.contains("ScheduledThreadPoolExecutor")).isFalse();
        assertThat(s.contains("ArrayBlockingQueue")).isFalse();
    }

    @Test void theTestButtonStillSendsDirectlyAndDoesNotCountAgainstTheWebhook() throws Exception {
        String s = read("WebhookService.java");
        assertThat(s.contains("sender.send(w, WebhookEvent.PING, body, UUID.randomUUID().toString())")).isTrue();
        assertThat(s.contains("sender.record(w.getId(), tenantId, d, true)")).isTrue();
    }

    @Test void theWorkerClaimsWithALeaseAndSkipsRowsAnotherServerHolds() throws Exception {
        String d = read("WebhookDispatcher.java");
        assertThat(d.contains("FOR UPDATE OF o SKIP LOCKED")).isTrue();
        assertThat(d.contains("o.status IN ('PENDING', 'RETRY') AND o.next_attempt_at <= now()")).isTrue();
        assertThat(d.contains("w.deleted_at IS NULL AND w.active = TRUE AND w.suspended_at IS NULL")).isTrue();
        assertThat(d.contains("CrmOutboxRules.LEASE")).isTrue();
        assertThat(d.contains("@Scheduled(fixedDelayString")).isTrue();
    }

    @Test void everyStatusTheWorkerWritesIsOneTheTableAllows() throws Exception {
        String d = read("WebhookDispatcher.java");
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1023__crm_webhook_outbox.sql"));
        for (String status : new String[]{"DELIVERED", "RETRY", "DEAD"}) {
            assertThat(d.contains("SET status = '" + status + "'")).isTrue();
            assertThat(sql.contains("'" + status + "'")).isTrue();
        }
    }

    @Test void theOutboxInsertMatchesTheTable() throws Exception {
        String o = read("WebhookOutbox.java");
        assertThat(o.contains("INSERT INTO crm_webhook_outbox (id, tenant_id, webhook_id, event, payload) VALUES (?, ?, ?, ?, ?)")).isTrue();
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1023__crm_webhook_outbox.sql"));
        for (String col : new String[]{"id ", "tenant_id", "webhook_id", "event ", "payload"}) assertThat(sql.contains(col)).isTrue();
    }

    @Test void finishedMessagesAreRemovedAfterTheKeepPeriod() throws Exception {
        String d = read("WebhookDispatcher.java");
        assertThat(d.contains("DELETE FROM crm_webhook_outbox WHERE status IN ('DELIVERED', 'DEAD')")).isTrue();
        assertThat(d.contains("CrmOutboxRules.KEEP_DAYS")).isTrue();
    }
}

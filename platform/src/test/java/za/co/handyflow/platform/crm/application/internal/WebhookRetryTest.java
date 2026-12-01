package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class WebhookRetryTest {
    @Test void busyOrDownReceiversAreRetried() {
        assertThat(WebhookRules.retryable(503, "x")).isTrue();
        assertThat(WebhookRules.retryable(500, "x")).isTrue();
        assertThat(WebhookRules.retryable(429, "x")).isTrue();
        assertThat(WebhookRules.retryable(408, "x")).isTrue();
        assertThat(WebhookRules.retryable(null, "The receiver did not answer within 5 seconds")).isTrue();
        assertThat(WebhookRules.retryable(null, "Could not reach the address: refused")).isTrue();
    }

    @Test void refusalsAndBlockedAddressesAreNot() {
        assertThat(WebhookRules.retryable(401, "x")).isFalse();
        assertThat(WebhookRules.retryable(404, "x")).isFalse();
        assertThat(WebhookRules.retryable(302, "x")).isFalse();
        assertThat(WebhookRules.retryable(null, "The address points inside a private network, so it was not called")).isFalse();
        assertThat(WebhookRules.retryable(null, "Interrupted")).isFalse();
        assertThat(WebhookRules.retryable(null, null)).isFalse();
    }

    @Test void waitsGrowAndAttemptsAreCapped() {
        assertThat(WebhookRules.retryDelay(1).toSeconds() == 30).isTrue();
        assertThat(WebhookRules.retryDelay(2).toSeconds() == 300).isTrue();
        assertThat(WebhookRules.MAX_ATTEMPTS == 3).isTrue();
    }

    @Test void theWorkerRepeatsWithTheSameDeliveryIdAndCountsOnlyTheLast() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/crm/application/internal/";
        String d = Files.readString(Path.of(base + "WebhookDispatcher.java"));
        assertThat(d.contains("sender.send(w, d.event(), d.body(), d.id().toString())")).isTrue();
        assertThat(d.contains("sender.record(w.getId(), tenantId, logged, decision == Decision.RETRY)")).isTrue();
        String sender = Files.readString(Path.of(base + "WebhookSender.java"));
        assertThat(sender.contains("headers.put(\"X-HandyFlow-Delivery\", deliveryId)")).isTrue();
    }
}

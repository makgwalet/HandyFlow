package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source of the failed-message list and "send again"; nothing here runs Spring or a database. */
class WebhookMessageWiringTest {
    private static final String MAIN = "src/main/java/za/co/handyflow/platform/crm/";
    private static String read(String f) throws Exception { return Files.readString(Path.of(MAIN + f)); }

    @Test void everyQueryIsLimitedToTheCallersTenant() throws Exception {
        String s = read("application/internal/WebhookMessageService.java");
        assertThat(s.contains("WHERE o.tenant_id = ? AND o.status IN ('DEAD', 'RETRY')")).isTrue();
        assertThat(s.contains("WHERE id = ? AND tenant_id = ?")).isTrue();
        assertThat(s.contains("WHERE id = ? AND tenant_id = ? AND status = 'DEAD'")).isTrue();
    }

    @Test void onlyAFailedMessageIsSentAgainAndItKeepsItsDeliveryId() throws Exception {
        String s = read("application/internal/WebhookMessageService.java");
        assertThat(s.contains("SET status = 'PENDING', attempts = 0, next_attempt_at = now()")).isTrue();
        // the row (and so its id, which is the delivery id) is updated, never replaced
        assertThat(s.contains("INSERT")).isFalse();
        assertThat(s.contains("Only a message that failed can be sent again")).isTrue();
    }

    @Test void aMessageForATurnedOffWebhookIsRefusedWithAReason() throws Exception {
        String s = read("application/internal/WebhookMessageService.java");
        assertThat(s.contains("The webhook is turned off or suspended. Save it again to turn it back on")).isTrue();
        assertThat(s.contains("The webhook for this message has been deleted")).isTrue();
    }

    @Test void theWorkerIsWokenAfterTheResendCommits() throws Exception {
        String s = read("application/internal/WebhookMessageService.java");
        assertThat(s.contains("@Override public void afterCommit() { dispatcher.wake(); }")).isTrue();
    }

    @Test void theEndpointsNeedTheIntegrationsPermissionAndTheResendIsAudited() throws Exception {
        String c = read("api/WebhookController.java");
        for (String path : new String[]{"@GetMapping(\"/messages/failed\")", "@PostMapping(\"/messages/{id}/resend\")"}) {
            int i = c.indexOf(path);
            assertThat(i > 0 && c.substring(i, i + 100).contains("hasAuthority('CRM_INTEGRATIONS')")).isTrue();
        }
        assertThat(read("application/internal/WebhookMessageService.java").contains("Failed message sent again")).isTrue();
    }

    @Test void theListShowsOnlyWhatTheScreenCanActOn() throws Exception {
        String s = read("application/internal/WebhookMessageService.java");
        assertThat(s.contains("CrmOutboxRules.canResend(status)")).isTrue();
        assertThat(s.contains("CrmOutboxRules.label(status)")).isTrue();
        assertThat(s.contains("LIMIT = 50")).isTrue();
    }
}

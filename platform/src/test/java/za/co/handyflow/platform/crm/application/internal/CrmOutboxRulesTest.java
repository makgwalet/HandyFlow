package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.application.internal.CrmOutboxRules.Decision;

class CrmOutboxRulesTest {

    @Test void aSuccessIsDeliveredWhateverTheAttempt() {
        assertThat(CrmOutboxRules.decide(true, 1, 200, "Delivered (200)")).isEqualTo(Decision.DELIVERED);
        assertThat(CrmOutboxRules.decide(true, 3, 204, null)).isEqualTo(Decision.DELIVERED);
    }

    @Test void aBusyOrDownReceiverIsTriedAgainUntilTheLastAttempt() {
        assertThat(CrmOutboxRules.decide(false, 1, 503, "x")).isEqualTo(Decision.RETRY);
        assertThat(CrmOutboxRules.decide(false, 2, 429, "x")).isEqualTo(Decision.RETRY);
        assertThat(CrmOutboxRules.decide(false, 1, null, "The receiver did not answer within 5 seconds")).isEqualTo(Decision.RETRY);
        assertThat(CrmOutboxRules.decide(false, 2, null, "Could not reach the address: refused")).isEqualTo(Decision.RETRY);
        assertThat(CrmOutboxRules.decide(false, WebhookRules.MAX_ATTEMPTS, 503, "x")).isEqualTo(Decision.DEAD);
    }

    @Test void aRefusalOrABlockedAddressIsNotRepeated() {
        assertThat(CrmOutboxRules.decide(false, 1, 404, "x")).isEqualTo(Decision.DEAD);
        assertThat(CrmOutboxRules.decide(false, 1, 401, "x")).isEqualTo(Decision.DEAD);
        assertThat(CrmOutboxRules.decide(false, 1, 302, "x")).isEqualTo(Decision.DEAD);
        assertThat(CrmOutboxRules.decide(false, 1, null, "The address points inside a private network, so it was not called")).isEqualTo(Decision.DEAD);
    }

    @Test void theWaitGrowsAndFinishedMessagesAreKept() {
        assertThat(CrmOutboxRules.delay(1).toSeconds()).isEqualTo(30L);
        assertThat(CrmOutboxRules.delay(2).toMinutes()).isEqualTo(5L);
        assertThat(CrmOutboxRules.KEEP_DAYS).isEqualTo(30);
        assertThat(CrmOutboxRules.LEASE.toMinutes()).isEqualTo(2L);
    }

    @Test void onlyAGivenUpMessageCanBeSentAgain() {
        assertThat(CrmOutboxRules.canResend("DEAD")).isTrue();
        assertThat(CrmOutboxRules.canResend("PENDING")).isFalse();
        assertThat(CrmOutboxRules.canResend("RETRY")).isFalse();
        assertThat(CrmOutboxRules.canResend("DELIVERED")).isFalse();
        assertThat(CrmOutboxRules.canResend(null)).isFalse();
    }

    @Test void everyStatusHasAReadableLabel() {
        assertThat(CrmOutboxRules.label("PENDING")).isEqualTo("Waiting to send");
        assertThat(CrmOutboxRules.label("RETRY")).isEqualTo("Will try again");
        assertThat(CrmOutboxRules.label("DELIVERED")).isEqualTo("Delivered");
        assertThat(CrmOutboxRules.label("DEAD")).isEqualTo("Failed");
        assertThat(CrmOutboxRules.label("nonsense")).isEqualTo("Unknown");
        assertThat(CrmOutboxRules.label(null)).isEqualTo("Unknown");
    }

    @Test void theMigrationAllowsExactlyTheStatusesTheRulesUse() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1023__crm_webhook_outbox.sql"));
        assertThat(sql.contains("CHECK (status IN ('PENDING', 'RETRY', 'DELIVERED', 'DEAD'))")).isTrue();
        assertThat(sql.contains("REFERENCES crm_webhooks (id)")).isTrue();
        assertThat(sql.contains("WHERE status IN ('PENDING', 'RETRY')")).isTrue();
        assertThat(CrmOutboxRules.PENDING + CrmOutboxRules.RETRY + CrmOutboxRules.DELIVERED + CrmOutboxRules.DEAD).isEqualTo("PENDINGRETRYDELIVEREDDEAD");
    }
}

package za.co.handyflow.platform.crm;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CrmWebhookSecretWiringTest {
    @Test void secretIsEncryptedAndTheColumnCanHoldIt() throws Exception {
        String w = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/domain/model/Webhook.java"));
        int i = w.indexOf("private String secret;");
        assertThat(i > 0).isTrue();
        String before = w.substring(Math.max(0, i - 400), i);
        assertThat(before.contains("@Convert(converter = za.co.handyflow.platform.shared.EncryptedStringConverter.class)")).isTrue();
        assertThat(before.contains("columnDefinition = \"TEXT\"")).isTrue();
        assertThat(before.contains("length = 80")).isFalse();
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1021__crm_webhook_secret_encrypted.sql"));
        assertThat(sql.contains("ALTER TABLE crm_webhooks ALTER COLUMN secret TYPE TEXT")).isTrue();
    }

    @Test void nothingReadsTheSecretOutsideTheEntity() throws Exception {
        for (String f : new String[] {"api/WebhookController.java", "dto/WebhookResponse.java"}) {
            String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/" + f));
            assertThat(s.contains("getSecret()")).as(f).isFalse();
        }
    }

    @Test void backfillIsOptInAndSkipsWhatIsAlreadyEncrypted() throws Exception {
        String b = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/CrmWebhookSecretBackfill.java"));
        assertThat(b.contains("@ConditionalOnProperty(name = \"app.crm.encrypt-webhook-secrets\", havingValue = \"true\")")).isTrue();
        assertThat(b.contains("secret NOT LIKE '") && b.contains("EncryptedValue.PREFIX")).isTrue();
    }
}

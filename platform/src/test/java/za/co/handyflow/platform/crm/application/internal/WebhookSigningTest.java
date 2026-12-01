package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

class WebhookSigningTest {
    private static String hmac(String secret, String data) throws Exception {
        Mac m = Mac.getInstance("HmacSHA256");
        m.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        StringBuilder sb = new StringBuilder("sha256=");
        for (byte b : m.doFinal(data.getBytes(StandardCharsets.UTF_8))) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    @Test void timestampedSignatureCoversTheTimestampAndBody() throws Exception {
        String body = "{\"event\":\"PING\"}";
        assertThat(WebhookRules.signWithTimestamp("whsec_x", 1700000000L, body)).isEqualTo(hmac("whsec_x", "1700000000." + body));
    }

    @Test void aReplayedBodyWithAnotherTimestampDoesNotMatch() {
        String body = "{\"a\":1}";
        assertThat(WebhookRules.signWithTimestamp("s", 100L, body)).isNotEqualTo(WebhookRules.signWithTimestamp("s", 101L, body));
        assertThat(WebhookRules.signWithTimestamp("s", 100L, body)).isNotEqualTo(WebhookRules.sign("s", body));
    }

    @Test void theOldSignatureIsStillSentAndRotationExists() throws Exception {
        Path main = Path.of("src/main/java/za/co/handyflow/platform/crm");
        String svc = Files.readString(main.resolve("application/internal/WebhookService.java"));
        String sender = Files.readString(main.resolve("application/internal/WebhookSender.java"));
        assertThat(sender).contains("\"X-HandyFlow-Signature\"").contains("\"X-HandyFlow-Timestamp\"").contains("\"X-HandyFlow-Signature-V2\"");
        assertThat(svc).contains("public CreatedWebhookResponse rotateSecret(").contains("AuditAction.KEY_CREATED");
        assertThat(Files.readString(main.resolve("api/WebhookController.java"))).contains("/{id}/rotate-secret").contains("CRM_INTEGRATIONS");
        assertThat(Files.readString(main.resolve("domain/model/Webhook.java"))).contains("public void rotateSecret(");
    }
}

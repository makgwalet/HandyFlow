package za.co.handyflow.platform.crm.application.internal;

import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.EncryptedValue;
import za.co.handyflow.platform.shared.FieldEncryptionService;

/**
 * One-off job: encrypts webhook signing secrets saved as plain text before they were encrypted at rest. Runs at startup only
 * when {@code app.crm.encrypt-webhook-secrets=true}, across all tenants. Safe to run twice: encrypted rows are skipped.
 * Switch the property off again afterwards.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.crm.encrypt-webhook-secrets", havingValue = "true")
public class CrmWebhookSecretBackfill implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final FieldEncryptionService encryption;

    @Override
    public void run(ApplicationArguments args) {
        int done = 0;
        while (true) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT id, secret AS v FROM crm_webhooks WHERE secret IS NOT NULL AND secret <> '' AND secret NOT LIKE '"
                            + EncryptedValue.PREFIX + "%' LIMIT 500");
            if (rows.isEmpty()) break;
            for (Map<String, Object> r : rows) {
                jdbc.update("UPDATE crm_webhooks SET secret = ? WHERE id = ?", EncryptedValue.wrap(encryption.encrypt((String) r.get("v"))), r.get("id"));
                done++;
            }
        }
        log.info("[CRM] Webhook secret backfill finished: {} secrets encrypted", done);
    }
}

package za.co.handyflow.platform.privacy.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Map;
import java.util.UUID;

/** Writes into the company's own access log (access_audit_events), in the caller's transaction, where administrators already look. */
final class PrivacyLog {

    private static final ObjectMapper JSON = new ObjectMapper();

    private PrivacyLog() {}

    static void write(JdbcTemplate jdbc, UUID tenant, UUID by, String byName, String action, String type, UUID id, String label, Map<String, ?> details) {
        jdbc.update("INSERT INTO access_audit_events (tenant_id, actor_id, actor_name, action, target_type, target_id, target_label, after_json) VALUES (?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb))",
                tenant, by, byName, action, type, id, label, json(details));
    }

    static String json(Object o) {
        try { return o == null ? null : JSON.writeValueAsString(o); } catch (JsonProcessingException e) { throw new IllegalStateException(e); }
    }
}
